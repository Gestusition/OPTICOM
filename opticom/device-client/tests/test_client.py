import asyncio
import json
import logging
import threading
import time
from types import SimpleNamespace

import pytest
import websockets

import hardware_adapter
from device_client import REPLACED, Config, DeviceClient, Refused, load_config


class Door:
    """Hardware that remembers what happened."""

    name = "test"

    def __init__(self, seconds=0.0, works=True, stuck=0):
        self.seconds, self.works, self.opened, self.cleaned = seconds, works, 0, False
        self.stuck = stuck  # how often switching off fails

    def on_button(self, callback):
        self.press = callback

    def open_door(self, opened):
        if not self.works:
            raise RuntimeError("no relay")
        self.opened += 1
        opened()
        time.sleep(self.seconds)

    def close_door(self):
        self.stuck -= 1
        return self.stuck < 0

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

    async def order(self, action_id, wait=0.0):
        """Ask for the door, and allow it after `wait` seconds when the panel is ready."""
        await self.send("DOOR_REQUESTED", actionId=action_id)
        await until(lambda: {"actionId": action_id} in self.of("DOOR_READY"))
        await asyncio.sleep(wait)
        await self.send("OPEN_DOOR", actionId=action_id)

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
        await s.backend.order("a1")
        await until(lambda: s.backend.of("OPEN_DOOR_ACK"))
        assert s.door.opened == 1
        assert s.backend.of("OPEN_DOOR_ACK") == [{"actionId": "a1", "ok": True}]
    scenario(test)


def test_broken_relay_is_reported():
    async def test(s):
        await until(lambda: s.client._ws)
        await s.backend.order("a1")
        await until(lambda: s.backend.of("OPEN_DOOR_ACK"))
        assert s.backend.of("OPEN_DOOR_ACK")[0]["ok"] is False
    scenario(test, Door(works=False))


def test_heartbeats_go_on_while_the_door_is_open():
    async def test(s):
        await until(lambda: s.client._ws)
        await s.backend.order("a1")
        await until(lambda: len(s.backend.of("HEARTBEAT")) >= 5)
        assert s.client._opening  # still open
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
            await s.backend.order(str(round_number))
            await until(lambda: {"actionId": str(round_number), "ok": True}
                        in s.backend.of("OPEN_DOOR_ACK"))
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


def test_late_order_does_not_open_the_door():
    async def test(s):
        await until(lambda: s.client._ws)
        await s.backend.order("a1", wait=0.3)
        await until(lambda: s.backend.of("OPEN_DOOR_ACK"))
        assert s.backend.of("OPEN_DOOR_ACK") == [{"actionId": "a1", "ok": False}]
        assert s.door.opened == 0
    scenario(test, confirm_seconds=0.1)


def test_repeated_and_unasked_orders_do_not_open_the_door():
    async def test(s):
        await until(lambda: s.client._ws)
        await s.backend.send("OPEN_DOOR", actionId="never asked")
        await s.backend.order("a1")
        await until(lambda: s.backend.of("OPEN_DOOR_ACK") and not s.client._opening)
        await s.backend.send("OPEN_DOOR", actionId="a1")
        await s.backend.send("DOOR_REQUESTED", actionId="a2")
        await until(lambda: len(s.backend.of("DOOR_READY")) == 2)
        await s.backend.send("DOOR_EXPIRED", actionId="a2")
        await s.backend.send("OPEN_DOOR", actionId="a2")
        await asyncio.sleep(0.1)
        assert s.door.opened == 1
    scenario(test)


def test_an_order_does_not_survive_the_connection():
    async def test(s):
        await until(lambda: s.client._ws)
        await s.backend.send("DOOR_REQUESTED", actionId="a1")
        await until(lambda: s.backend.of("DOOR_READY"))
        await s.backend.sockets[-1].close()
        await until(lambda: s.backend.connections == 2 and s.client._ws)
        await s.backend.send("OPEN_DOOR", actionId="a1")
        await asyncio.sleep(0.1)
        assert s.door.opened == 0
    scenario(test)


def test_many_orders_share_one_opening():
    async def test(s):
        await until(lambda: s.client._ws)
        for i in range(6):
            await s.backend.order(str(i))
        await until(lambda: len(s.backend.of("OPEN_DOOR_ACK")) == 6)
        await until(lambda: not s.client._opening)
        assert s.door.opened == 1 and all(a["ok"] for a in s.backend.of("OPEN_DOOR_ACK"))
    scenario(test, Door(seconds=0.5))


def test_result_comes_when_the_door_opens_and_not_when_it_closes():
    async def test(s):
        await until(lambda: s.client._ws)
        await s.backend.order("a1")
        await until(lambda: s.backend.of("OPEN_DOOR_ACK"), 0.5)
    scenario(test, Door(seconds=1))


def test_result_is_sent_again_after_a_lost_connection():
    async def test(s):
        await until(lambda: s.client._ws)
        await s.backend.order("a1")
        await until(lambda: s.door.opened)
        s.backend.sockets[-1].transport.abort()
        s.backend.messages.clear()  # whatever came in was lost
        await until(lambda: s.backend.connections == 2 and s.backend.of("OPEN_DOOR_ACK"))
        assert s.backend.of("OPEN_DOOR_ACK") == [{"actionId": "a1", "ok": True}]
    scenario(test)


def test_stuck_relay_is_reported_until_it_is_off():
    async def test(s):
        await until(lambda: s.client._ws)
        await s.backend.order("a1")
        await until(lambda: len(s.backend.of("DOOR_STUCK")) == 2)
        assert s.backend.of("DOOR_STUCK") == [{"stuck": True}, {"stuck": False}]
    scenario(test, Door(stuck=1))


@pytest.mark.parametrize("text", ["", "null", "[]", "{}", '{"type": "X", "payload": null}',
                                  '{"type": "OPEN_DOOR", "payload": "abc"}'])
def test_unreadable_message_does_not_end_the_program(text):
    async def test(s):
        await until(lambda: s.client._ws)
        await s.backend.sockets[-1].send(text)
        await s.backend.order("a1")
        await until(lambda: s.door.opened)
        assert s.backend.connections == 1
    scenario(test)


def test_waits_when_another_panel_has_the_same_token(caplog):
    async def test(s):
        await until(lambda: s.client._ws)
        await s.backend.sockets[-1].close(REPLACED)
        await asyncio.sleep(0.3)
        assert s.backend.connections == 1 and "Another panel" in caplog.text
    scenario(test, replaced_seconds=10)


class FakeGpio:
    BCM = IN = OUT = PUD_UP = FALLING = None
    LOW, HIGH = 0, 1

    def __init__(self):
        self.state, self.broken = {}, 0

    def setmode(self, mode): pass
    def cleanup(self): pass

    def setup(self, pin, *args, initial=None, **kw):
        self.state[pin] = initial

    def output(self, pin, value):
        if self.broken:
            self.broken -= 1
            raise OSError("GPIO")
        self.state[pin] = value


@pytest.fixture
def gpio(monkeypatch):
    fake = FakeGpio()
    monkeypatch.setitem(__import__("sys").modules, "RPi", SimpleNamespace(GPIO=fake))
    monkeypatch.setitem(__import__("sys").modules, "RPi.GPIO", fake)
    return fake


@pytest.mark.parametrize("relay_on, on, off", [("high", 1, 0), ("low", 0, 1)])
def test_relay_always_closes_again(gpio, monkeypatch, relay_on, on, off):
    pi = hardware_adapter.RaspberryPiAdapter(relay_seconds=0, relay_on=relay_on)
    assert gpio.state[pi.RELAY] == off
    seen = []
    pi.open_door(lambda: seen.append(gpio.state[pi.RELAY]))
    assert seen == [on] and gpio.state[pi.RELAY] == off

    def fail(seconds):
        assert gpio.state[pi.RELAY] == on
        raise RuntimeError
    with monkeypatch.context() as m:
        m.setattr(hardware_adapter.time, "sleep", fail)
        with pytest.raises(RuntimeError):
            pi.open_door()
    assert gpio.state[pi.RELAY] == off
    gpio.state[pi.RELAY] = on
    pi.cleanup()
    assert gpio.state[pi.RELAY] == off


def test_switching_off_is_tried_again(gpio, monkeypatch):
    monkeypatch.setattr(hardware_adapter.time, "sleep", lambda s: None)
    pi = hardware_adapter.RaspberryPiAdapter(relay_seconds=0)
    pi.open_door(lambda: setattr(gpio, "broken", 0))
    gpio.state[pi.RELAY], gpio.broken = 1, 3
    assert pi.close_door() and gpio.state[pi.RELAY] == 0
    gpio.broken = 99
    assert pi.close_door() is False


def test_relay_off_works_without_a_token(gpio, monkeypatch):
    import device_client

    monkeypatch.setattr("sys.argv", ["device_client.py", "--mode", "pi", "--relay-off"])
    monkeypatch.setenv("DEVICE_RELAY_ON", "low")
    device_client.main()
    assert gpio.state[hardware_adapter.RaspberryPiAdapter.RELAY] == 1
