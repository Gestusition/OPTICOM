"""Opticom door panel: a simulator for the PC, or the real thing on a Raspberry Pi.

    python device_client.py                   settings from config.json
    python device_client.py --mode pi         button and relay of a Raspberry Pi
    python device_client.py --mode pi --relay-off    only locks the door, for systemd

The token of the panel comes from the environment (DEVICE_TOKEN), not from
config.json, so that it does not end up on GitHub.
"""
import argparse
import asyncio
import collections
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
REPLACED = 4000  # close code: another panel connected with the same token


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
    confirm_seconds: float = 5        # an order that takes longer does not open the door
    replaced_seconds: float = 60      # pause after another panel used the same token
    relay_on: str = "high"            # many cheap relay boards need "low"
    relay_off: bool = False           # only switch the relay off and end
    token: str = ""

    def check(self):
        if self.relay_on not in ("high", "low"):
            raise ValueError("relay_on is high or low.")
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
    parser.add_argument("--relay-on", choices=["high", "low"])
    parser.add_argument("--relay-off", action="store_const", const=True)
    given = {k: v for k, v in vars(parser.parse_args(args)).items() if v is not None}
    values = json.loads(path.read_text()) if path.exists() else {}
    known = {f.name for f in fields(Config)} - {"token", "relay_off"}
    unknown = values.keys() - known
    if unknown:
        raise ValueError(f"Unknown settings in {path.name}: {', '.join(sorted(unknown))}")
    for key, name in [("device_id", "DEVICE_ID"), ("backend_url", "BACKEND_WS_URL"),
                      ("mode", "DEVICE_MODE"), ("token", "DEVICE_TOKEN"),
                      ("apartment", "DEVICE_APARTMENT"), ("relay_on", "DEVICE_RELAY_ON")]:
        if env.get(name):
            values[key] = env[name]
    return Config(**{**values, **given})


class DeviceClient:
    def __init__(self, config, adapter):
        self.config, self.adapter = config, adapter
        self._ws = None
        self._asked = {}              # action id -> until when its order is fresh
        self._opening = None          # result of the opening that is going on
        # Kept for the next connection, as the last messages of a broken one can be lost.
        self._reports = collections.deque(maxlen=20)
        self._tasks = set()

    async def run(self):
        """Stay connected until the task is cancelled or the backend refuses the panel."""
        loop = asyncio.get_running_loop()
        self.adapter.on_button(
            lambda: loop.call_soon_threadsafe(self._start, self.press(self.config.apartment)))
        try:
            while True:
                pause = self.config.reconnect_seconds
                try:
                    async with websockets.connect(self.config.backend_url) as ws:
                        await self._session(ws)
                    if ws.close_code == REPLACED:
                        log.error("Another panel uses the token of this one. Give every panel its own")
                        pause = self.config.replaced_seconds
                    else:
                        log.warning("The backend closed the connection")
                except (OSError, asyncio.TimeoutError, websockets.WebSocketException) as e:
                    log.warning("No connection: %s", e)
                await asyncio.sleep(pause)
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
                try:
                    message = json.loads(raw)
                    kind, payload = message["type"], dict(message.get("payload") or {})
                except (AttributeError, KeyError, TypeError, ValueError):
                    log.warning("Cannot read a message of the backend")  # never stop for that
                    continue
                if kind == "REGISTER_ACK" and self._ws is None:
                    log.info("Connected as %s", self.config.device_id)
                    self._ws = ws
                    heartbeat = asyncio.create_task(self._heartbeat())
                    for report in list(self._reports):
                        await self._send("OPEN_DOOR_ACK", **report)
                elif self._ws is not None:
                    self._handle(kind, payload)
        except websockets.ConnectionClosed:
            pass
        finally:
            self._ws = None
            self._asked.clear()
            if heartbeat:
                heartbeat.cancel()
        if ws.close_code == 1008:
            raise Refused(ws.close_reason or "The backend refused this panel")

    def _handle(self, kind, payload):
        now, action_id = asyncio.get_running_loop().time(), payload.get("actionId")
        if kind == "DOOR_REQUESTED":
            # This message may have hung in the network for a long time, and the clock of a
            # Raspberry Pi can be wrong. So ask the backend whether it still counts.
            self._asked[action_id] = now + self.config.confirm_seconds
            self._start(self._send("DOOR_READY", actionId=action_id))
        elif kind == "OPEN_DOOR":
            until = self._asked.pop(action_id, None)
            if until is None:
                log.warning("Ignored an order that this panel did not ask for")
            elif now > until:
                log.warning("The order came too late, the door stays closed")
                self._start(self._report(action_id, False))
            else:
                # Not awaited here, so that heartbeats go on while the door is open.
                self._start(self._open_door(action_id))
        elif kind == "DOOR_EXPIRED":
            self._asked.pop(action_id, None)
            log.warning("The request was too old, the door stays closed")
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
        """Orders that come while the door is open share that opening, they never queue up."""
        if self._opening is None:
            self._opening = asyncio.get_running_loop().create_future()
            self._start(self._cycle(self._opening))
        await self._report(action_id, await asyncio.shield(self._opening))

    async def _cycle(self, result):
        """Switch the relay on and off. result becomes True at the moment the door opens."""
        loop = asyncio.get_running_loop()

        def opened():
            loop.call_soon_threadsafe(lambda: result.done() or result.set_result(True))

        try:
            await asyncio.to_thread(self.adapter.open_door, opened)
        except Exception:
            log.exception("The door relay failed")
        if not result.done():
            result.set_result(False)
        stuck = False
        while not await asyncio.to_thread(self.adapter.close_door):
            if not stuck:
                stuck = True
                log.critical("The relay cannot be switched off, the door may be OPEN")
                await self._send("DOOR_STUCK", stuck=True)
            await asyncio.sleep(1)
        if stuck:
            await self._send("DOOR_STUCK", stuck=False)
        self._opening = None

    async def _report(self, action_id, ok):
        report = {"actionId": action_id, "ok": ok}
        self._reports.append(report)
        await self._send("OPEN_DOOR_ACK", **report)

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
    client = DeviceClient(config, get_adapter(config.mode, config.relay_on))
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
        if config.relay_off:
            get_adapter(config.mode, config.relay_on).close_door()
            return
        config.check()
        asyncio.run(main_async(config))
    except (ValueError, Refused) as e:
        sys.exit(f"Error: {e}")
    except (KeyboardInterrupt, asyncio.CancelledError):
        print("Stopped")


if __name__ == "__main__":
    main()
