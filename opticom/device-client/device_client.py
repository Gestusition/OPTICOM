"""Opticom door panel: a simulator for the PC, or the real thing on a Raspberry Pi.

    python device_client.py                   settings from config.json
    python device_client.py --mode pi         button and relay of a Raspberry Pi

The token of the panel comes from the environment (DEVICE_TOKEN), not from
config.json, so that it does not end up on GitHub.
"""
import argparse
import asyncio
import contextlib
import json
import logging
import os
import signal
import sys
import threading
from dataclasses import dataclass, fields
from pathlib import Path
from urllib.parse import urlsplit

import websockets

from hardware_adapter import get_adapter

log = logging.getLogger("device-client")
CONFIG_PATH = Path(__file__).parent / "config.json"


class Refused(Exception):
    """The backend does not accept this panel. Trying again would not help."""


@dataclass
class Config:
    device_id: str = "PANEL_A_001"
    backend_url: str = "ws://localhost:8080/ws/device"
    mode: str = "simulator"
    apartment: str = "5"              # whom the single button of the Pi calls
    heartbeat_seconds: float = 30
    reconnect_seconds: float = 5
    token: str = ""

    def check(self):
        if not self.token:
            raise ValueError("Set DEVICE_TOKEN to the token that the backend gave this panel.")
        url = urlsplit(self.backend_url)
        if url.scheme != "wss" and url.hostname not in ("localhost", "127.0.0.1", "::1"):
            log.warning("The connection to %s is not encrypted: anyone on the way can read "
                        "the token. Use wss://.", url.hostname)


def load_config(args=None, env=os.environ, path=CONFIG_PATH):
    """Later sources win: config.json, environment, command line."""
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--device-id")
    parser.add_argument("--backend-url")
    parser.add_argument("--mode", choices=["simulator", "pi"])
    parser.add_argument("--apartment")
    given = {k: v for k, v in vars(parser.parse_args(args)).items() if v is not None}
    values = json.loads(path.read_text()) if path.exists() else {}
    known = {f.name for f in fields(Config)} - {"token"}
    unknown = values.keys() - known
    if unknown:
        raise ValueError(f"Unknown settings in {path.name}: {', '.join(sorted(unknown))}")
    for key, name in [("device_id", "DEVICE_ID"), ("backend_url", "BACKEND_WS_URL"),
                      ("mode", "DEVICE_MODE"), ("token", "DEVICE_TOKEN")]:
        if env.get(name):
            values[key] = env[name]
    return Config(**{**values, **given})


class DeviceClient:
    def __init__(self, config, adapter):
        self.config, self.adapter = config, adapter
        self._ws = None
        self._door = asyncio.Lock()   # one opening after the other
        self._tasks = set()

    async def run(self):
        """Stay connected until the task is cancelled or the backend refuses the panel."""
        loop = asyncio.get_running_loop()
        self.adapter.on_button(
            lambda: loop.call_soon_threadsafe(self._start, self.press(self.config.apartment)))
        try:
            while True:
                try:
                    async with websockets.connect(self.config.backend_url) as ws:
                        await self._session(ws)
                    log.warning("The backend closed the connection")
                except (OSError, asyncio.TimeoutError, websockets.WebSocketException) as e:
                    log.warning("No connection: %s", e)
                await asyncio.sleep(self.config.reconnect_seconds)
        finally:
            self.adapter.cleanup()

    async def press(self, apartment):
        """Ring at an apartment. Returns False without a connection."""
        if self._ws is None:
            log.warning("Not connected, nobody was called")
            return False
        log.info("Calling apartment %s", apartment)
        return await self._send("BUTTON_PRESS", apartmentNumber=str(apartment))

    async def _session(self, ws):
        await ws.send(json.dumps({"type": "REGISTER", "payload": {
            "deviceId": self.config.device_id, "token": self.config.token,
            "hwInfo": self.adapter.name}}))
        heartbeat = None
        try:
            async for raw in ws:
                message = json.loads(raw)
                kind, payload = message.get("type"), message.get("payload", {})
                if kind == "REGISTER_ACK":
                    log.info("Connected as %s", self.config.device_id)
                    self._ws = ws
                    heartbeat = asyncio.create_task(self._heartbeat())
                elif self._ws is not None:
                    self._handle(kind, payload)
        except websockets.ConnectionClosed:
            pass
        finally:
            self._ws = None
            if heartbeat:
                heartbeat.cancel()
        if ws.close_code == 1008:
            raise Refused(ws.close_reason or "The backend refused this panel")

    def _handle(self, kind, payload):
        if kind == "OPEN_DOOR":
            # Not awaited here, so that heartbeats go on while the door is open.
            self._start(self._open_door(payload.get("actionId")))
        elif kind == "CALL_INITIATED":
            log.info("Call %s for apartment %s", payload.get("callId"), payload.get("apartmentNumber"))
            if not payload.get("notified"):
                log.warning("Nobody in this apartment has the page open")
        elif kind in ("CALL_ANSWERED", "CALL_REJECTED"):
            log.info("Call %s: %s", payload.get("callId"), kind[5:].lower())
        elif kind == "CALL_FAILED":
            log.warning("Apartment %s: %s", payload.get("apartmentNumber"), payload.get("reason"))
        else:
            log.warning("Unknown message: %s", kind)

    async def _open_door(self, action_id):
        async with self._door:
            opened = await asyncio.to_thread(self.adapter.open_door)
        await self._send("OPEN_DOOR_ACK", actionId=action_id, ok=opened)

    async def _heartbeat(self):
        while True:
            await asyncio.sleep(self.config.heartbeat_seconds)
            await self._send("HEARTBEAT")

    async def _send(self, kind, **payload):
        ws = self._ws
        if ws is None:
            return False
        try:
            await ws.send(json.dumps({"type": kind, "payload": payload}))
            return True
        except websockets.ConnectionClosed:
            return False

    def _start(self, coroutine):
        task = asyncio.create_task(coroutine)
        self._tasks.add(task)
        task.add_done_callback(self._tasks.discard)


def read_keyboard(client, loop):
    """Simulator: every line is an apartment number."""
    print("Type an apartment number and press Enter to ring. Ctrl+C ends the program.")
    for line in sys.stdin:
        apartment = line.strip() or client.config.apartment
        loop.call_soon_threadsafe(client._start, client.press(apartment))


async def main_async(config):
    client = DeviceClient(config, get_adapter(config.mode))
    loop = asyncio.get_running_loop()
    task = asyncio.current_task()
    with contextlib.suppress(NotImplementedError):  # Windows
        loop.add_signal_handler(signal.SIGTERM, task.cancel)
    if config.mode == "simulator":
        threading.Thread(target=read_keyboard, args=(client, loop), daemon=True).start()
    await client.run()


def main():
    logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
    try:
        config = load_config()
        config.check()
        asyncio.run(main_async(config))
    except (ValueError, Refused) as e:
        sys.exit(f"Error: {e}")
    except (KeyboardInterrupt, asyncio.CancelledError):
        print("Stopped")


if __name__ == "__main__":
    main()
