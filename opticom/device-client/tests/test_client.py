import asyncio
import json
import logging
import threading
import time
from types import SimpleNamespace

import pytest
import websockets

import hardware_adapter
from device_client import Config, DeviceClient, Refused, load_config


class Door:
    """Hardware that remembers what happened."""

    name = "test"

    def __init__(self, seconds=0.0, works=True):
        self.seconds, self.works, self.opened, self.cleaned = seconds, works, 0, False

    def on_button(self, callback):
        self.press = callback

    def open_door(self):
        time.sleep(self.seconds)
        self.opened += 1
        return self.works

    def cleanup(self):
        self.cleaned = True


class Backend:
    """A backend that accepts the token 'right' and keeps every message."""

    def __init__(self):
        self.messages, self.sockets, self.connections = [], [], 0

    async def __call__(self, ws):
        self.connections += 1
        first = json.loads(await ws.recv())
        if first["payload"].get("token") != "right":
            await ws.close(1008, "Unknown device or wrong token")
            return
        self.sockets.append(ws)
        await self.send("REGISTER_ACK")
        async for raw in ws:
            self.messages.append(json.loads(raw))

    async def send(self, kind, **payload):
        await self.sockets[-1].send(json.dumps({"type": kind, "payload": payload}))

    def of(self, kind):
        return [m["payload"] for m in self.messages if m["type"] == kind]


async def until(check, seconds=3):
    async with asyncio.timeout(seconds):
        while not check():
            await asyncio.sleep(0.01)


def scenario(test, door=None, **settings):
    async def run():
        backend, hardware = Backend(), door or Door()
        async with websockets.serve(backend, "127.0.0.1", 0) as server:
            port = server.sockets[0].getsockname()[1]
            config = Config(**{"backend_url": f"ws://127.0.0.1:{port}", "token": "right",
                               "reconnect_seconds": 0.05, **settings})
            client = DeviceClient(config, hardware)
            task = asyncio.create_task(client.run())
            try:
                await test(SimpleNamespace(client=client, backend=backend, door=hardware, task=task))
            finally:
                task.cancel()
                await asyncio.gather(task, return_exceptions=True)
        assert hardware.cleaned

    asyncio.run(run())


def test_door_opens_and_the_result_is_reported():
    async def test(s):
        await until(lambda: s.client._ws)
        await s.backend.send("OPEN_DOOR", actionId="a1")
        await until(lambda: s.backend.of("OPEN_DOOR_ACK"))
        assert s.door.opened == 1
        assert s.backend.of("OPEN_DOOR_ACK") == [{"actionId": "a1", "ok": True}]
    scenario(test)


def test_broken_relay_is_reported():
    async def test(s):
        await until(lambda: s.client._ws)
        await s.backend.send("OPEN_DOOR", actionId="a1")
        await until(lambda: s.backend.of("OPEN_DOOR_ACK"))
        assert s.backend.of("OPEN_DOOR_ACK")[0]["ok"] is False
    scenario(test, Door(works=False))


def test_heartbeats_go_on_while_the_door_is_open():
    async def test(s):
        await until(lambda: s.client._ws)
        await s.backend.send("OPEN_DOOR", actionId="a1")
        await until(lambda: len(s.backend.of("HEARTBEAT")) >= 5)
        assert not s.backend.of("OPEN_DOOR_ACK")
    scenario(test, Door(seconds=1), heartbeat_seconds=0.03)


def test_button_on_another_thread_rings():
    async def test(s):
        await until(lambda: s.client._ws)
        threading.Thread(target=s.door.press).start()
        await until(lambda: s.backend.of("BUTTON_PRESS"))
        assert s.backend.of("BUTTON_PRESS") == [{"apartmentNumber": "12"}]
    scenario(test, apartment="12")


def test_connects_again_and_works():
    async def test(s):
        for round_number in (1, 2, 3):
            await until(lambda: s.backend.connections == round_number and s.client._ws)
            await s.backend.send("OPEN_DOOR", actionId=str(round_number))
            await until(lambda: len(s.backend.of("OPEN_DOOR_ACK")) == round_number)
            await s.backend.sockets[-1].close()
        assert s.door.opened == 3
    scenario(test)


def test_wrong_token_ends_the_program():
    async def test(s):
        with pytest.raises(Refused, match="wrong token"):
            await asyncio.wait_for(asyncio.shield(s.task), 3)
        assert s.backend.connections == 1
    scenario(test, token="wrong")


def test_press_without_a_connection():
    client = DeviceClient(Config(token="x"), Door())
    assert asyncio.run(client.press("5")) is False


def test_settings_order_and_mistakes(tmp_path):
    path = tmp_path / "config.json"
    path.write_text('{"device_id": "FILE", "apartment": "3"}')
    config = load_config(["--device-id", "ARG"], {"DEVICE_ID": "ENV", "DEVICE_TOKEN": "t"}, path)
    assert (config.device_id, config.apartment, config.token) == ("ARG", "3", "t")
    path.write_text('{"token": "secret"}')  # must not be in a file that is on GitHub
    with pytest.raises(ValueError, match="token"):
        load_config([], {}, path)
    with pytest.raises(ValueError, match="DEVICE_TOKEN"):
        Config().check()


def test_warns_about_an_unencrypted_connection(caplog):
    with caplog.at_level(logging.WARNING):
        Config(token="t", backend_url="ws://localhost:8080/x").check()
        Config(token="t", backend_url="wss://example.org/x").check()
        assert not caplog.records
        Config(token="t", backend_url="ws://192.168.1.5/x").check()
        assert "not encrypted" in caplog.text


class FakeGpio:
    BCM = IN = OUT = PUD_UP = FALLING = None
    LOW, HIGH = 0, 1

    def __init__(self):
        self.state = {}

    def setmode(self, mode): pass
    def setup(self, pins, *args, **kw): pass
    def cleanup(self): pass

    def output(self, pins, value):
        self.state.update(dict.fromkeys(pins, value))


def test_relay_always_closes_again(monkeypatch):
    gpio = FakeGpio()
    monkeypatch.setitem(__import__("sys").modules, "RPi", SimpleNamespace(GPIO=gpio))
    monkeypatch.setitem(__import__("sys").modules, "RPi.GPIO", gpio)
    pi = hardware_adapter.RaspberryPiAdapter(relay_seconds=0)
    assert pi.open_door() and gpio.state[pi.RELAY] == 0

    def fail(seconds):
        assert gpio.state[pi.RELAY] == 1
        raise RuntimeError
    monkeypatch.setattr(hardware_adapter.time, "sleep", fail)
    assert pi.open_door() is False and gpio.state[pi.RELAY] == 0
