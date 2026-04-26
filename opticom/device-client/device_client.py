"""
Opticom Device Client — Smart Building Intercom Panel Simulator

Connects to the Opticom backend via WebSocket.
Supports: registration, heartbeat, button press simulation, and door open commands.

Usage:
    python device_client.py                         # Uses defaults from config.json
    python device_client.py --device-id PANEL_B_001  # Override device ID
    python device_client.py --mode pi               # Raspberry Pi mode (GPIO)
"""

import asyncio
import json
import os
import sys
import signal
import logging
from pathlib import Path

try:
    import websockets
except ImportError:
    print("ERROR: Install dependencies first: pip install -r requirements.txt")
    sys.exit(1)

from hardware_adapter import get_adapter

# Logging setup
logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s [%(levelname)s] %(message)s",
    datefmt="%H:%M:%S"
)
log = logging.getLogger("device-client")

# Load config
CONFIG_PATH = Path(__file__).parent / "config.json"


def load_config() -> dict:
    """Load configuration from config.json and environment variables."""
    config = {
        "deviceId": "PANEL_A_001",
        "backendWsUrl": "ws://localhost:8080/ws/device",
        "mode": "simulator",
        "heartbeatInterval": 30,
        "reconnectDelay": 5,
    }

    if CONFIG_PATH.exists():
        with open(CONFIG_PATH) as f:
            file_config = json.load(f)
            config.update(file_config)

    # Environment overrides
    config["deviceId"] = os.getenv("DEVICE_ID", config["deviceId"])
    config["backendWsUrl"] = os.getenv("BACKEND_WS_URL", config["backendWsUrl"])
    config["mode"] = os.getenv("DEVICE_MODE", config["mode"])

    # CLI argument overrides
    for i, arg in enumerate(sys.argv[1:], 1):
        if arg == "--device-id" and i < len(sys.argv):
            config["deviceId"] = sys.argv[i + 1]
        elif arg == "--mode" and i < len(sys.argv):
            config["mode"] = sys.argv[i + 1]
        elif arg == "--backend-url" and i < len(sys.argv):
            config["backendWsUrl"] = sys.argv[i + 1]

    return config


class DeviceClient:
    """WebSocket client that simulates (or runs) an Opticom door panel."""

    def __init__(self, config: dict):
        self.config = config
        self.device_id = config["deviceId"]
        self.ws_url = config["backendWsUrl"]
        self.adapter = get_adapter(config["mode"])
        self.ws = None
        self.running = True

    async def connect(self):
        """Main connection loop with auto-reconnection."""
        while self.running:
            try:
                log.info(f"Connecting to {self.ws_url}...")
                async with websockets.connect(self.ws_url) as ws:
                    self.ws = ws
                    log.info("Connected!")
                    await self.register()
                    await asyncio.gather(
                        self.heartbeat_loop(),
                        self.listen_loop(),
                        self.input_loop(),
                    )
            except websockets.exceptions.ConnectionClosed:
                log.warning("Connection closed. Reconnecting...")
            except ConnectionRefusedError:
                log.warning("Connection refused. Is the backend running?")
            except Exception as e:
                log.error(f"Connection error: {e}")

            if self.running:
                delay = self.config["reconnectDelay"]
                log.info(f"Reconnecting in {delay}s...")
                await asyncio.sleep(delay)

    async def register(self):
        """Send REGISTER message to backend."""
        await self.send("REGISTER", {
            "deviceId": self.device_id,
            "hwInfo": self.adapter.get_hw_info(),
        })
        log.info(f"Registered as {self.device_id}")

    async def heartbeat_loop(self):
        """Send periodic heartbeat to keep connection alive."""
        interval = self.config["heartbeatInterval"]
        while self.running:
            await asyncio.sleep(interval)
            await self.send("HEARTBEAT", {"deviceId": self.device_id})
            log.debug("Heartbeat sent")

    async def listen_loop(self):
        """Listen for incoming commands from backend."""
        async for raw in self.ws:
            try:
                msg = json.loads(raw)
                msg_type = msg.get("type", "")
                payload = msg.get("payload", {})
                log.info(f"<< {msg_type}: {json.dumps(payload, indent=2)}")
                await self.handle_message(msg_type, payload)
            except json.JSONDecodeError:
                log.error(f"Invalid JSON received: {raw}")

    async def handle_message(self, msg_type: str, payload: dict):
        """Handle incoming backend messages."""
        if msg_type == "OPEN_DOOR":
            action_id = payload.get("actionId", "")
            author = payload.get("authorUserId", "unknown")
            log.info(f"🔓 OPEN_DOOR command received (action: {action_id}, by: {author})")

            # Activate door relay via hardware adapter
            success = self.adapter.open_relay()

            await self.send("OPEN_DOOR_ACK", {
                "deviceId": self.device_id,
                "actionId": action_id,
                "ok": success,
            })
            log.info(f"OPEN_DOOR_ACK sent (ok={success})")

        elif msg_type == "START_CALL":
            call_id = payload.get("callId", "")
            apt = payload.get("apartmentNumber", "")
            log.info(f"📞 START_CALL for apartment {apt} (callId: {call_id})")

        elif msg_type == "REGISTER_ACK":
            log.info("✅ Registration acknowledged by backend")

        elif msg_type == "PING":
            await self.send("PONG", {"deviceId": self.device_id})

    async def input_loop(self):
        """Handle local input (keyboard in simulator, GPIO in Pi mode)."""
        if self.config["mode"] == "simulator":
            await self.keyboard_input_loop()
        else:
            # In Pi mode, GPIO callbacks handle button presses
            # Just keep the loop alive
            while self.running:
                await asyncio.sleep(1)

    async def keyboard_input_loop(self):
        """Simulator mode: read keyboard input for button press simulation."""
        loop = asyncio.get_event_loop()
        while self.running:
            try:
                print("\n--- OPTICOM DEVICE SIMULATOR ---")
                print("Commands:")
                print("  [Enter]      - Simulate doorbell press (apt 5)")
                print("  [apt NUMBER] - Simulate doorbell to specific apartment")
                print("  [status]     - Show device status")
                print("  [quit]       - Exit")
                print("--------------------------------")

                line = await loop.run_in_executor(None, sys.stdin.readline)
                line = line.strip()

                if not line:
                    # Default: press button for apartment 5
                    await self.press_button("5")
                elif line.startswith("apt "):
                    apt = line.split(" ", 1)[1].strip()
                    await self.press_button(apt)
                elif line == "status":
                    log.info(f"Device: {self.device_id} | Mode: {self.config['mode']} | Connected: {self.ws is not None}")
                elif line == "quit":
                    self.running = False
                    break
                else:
                    print(f"Unknown command: {line}")

            except EOFError:
                break

    async def press_button(self, apartment_number: str):
        """Simulate a doorbell button press."""
        log.info(f"🔔 Button press → apartment {apartment_number}")
        self.adapter.press_button()
        await self.send("BUTTON_PRESS", {
            "deviceId": self.device_id,
            "apartmentNumber": apartment_number,
        })

    async def send(self, msg_type: str, payload: dict):
        """Send a JSON message to the backend."""
        if self.ws and self.ws.open:
            message = json.dumps({"type": msg_type, "payload": payload})
            await self.ws.send(message)
        else:
            log.warning(f"Cannot send {msg_type}: not connected")

    def shutdown(self):
        """Graceful shutdown."""
        log.info("Shutting down...")
        self.running = False
        self.adapter.cleanup()


def main():
    config = load_config()

    log.info("=" * 50)
    log.info("  OPTICOM Device Client")
    log.info(f"  Device ID:  {config['deviceId']}")
    log.info(f"  Mode:       {config['mode']}")
    log.info(f"  Backend:    {config['backendWsUrl']}")
    log.info("=" * 50)

    client = DeviceClient(config)

    # Handle graceful shutdown
    def signal_handler(sig, frame):
        client.shutdown()

    signal.signal(signal.SIGINT, signal_handler)
    signal.signal(signal.SIGTERM, signal_handler)

    asyncio.run(client.connect())


if __name__ == "__main__":
    main()
