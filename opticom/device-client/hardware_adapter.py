"""
Hardware Adapter — Abstraction layer for device I/O.

SimulatorAdapter: Console-based simulation for PC development.
RaspberryPiAdapter: GPIO-based I/O for Raspberry Pi deployment.
"""

import logging
import time

log = logging.getLogger("hardware")


class SimulatorAdapter:
    """PC development adapter — simulates hardware via console output."""

    def get_hw_info(self) -> str:
        return "Simulator/PC"

    def press_button(self):
        log.info("🔘 [SIMULATOR] Button pressed (simulated)")

    def open_relay(self) -> bool:
        log.info("🔓 [SIMULATOR] Door relay OPENED for 3 seconds (simulated)")
        time.sleep(0.5)  # Simulate relay timing
        log.info("🔒 [SIMULATOR] Door relay CLOSED (simulated)")
        return True

    def start_camera(self):
        log.info("📷 [SIMULATOR] Camera stream started (simulated)")

    def stop_camera(self):
        log.info("📷 [SIMULATOR] Camera stream stopped (simulated)")

    def cleanup(self):
        log.info("[SIMULATOR] Cleanup complete")


class RaspberryPiAdapter:
    """
    Raspberry Pi GPIO adapter.
    
    Wiring (default):
        - Button input:  GPIO 17 (BCM) with pull-up resistor
        - Relay output:  GPIO 27 (BCM) — active HIGH
        - LED indicator: GPIO 22 (BCM)
    """

    BUTTON_PIN = 17
    RELAY_PIN = 27
    LED_PIN = 22
    RELAY_OPEN_DURATION = 3  # seconds

    def __init__(self):
        try:
            import RPi.GPIO as GPIO
            self.GPIO = GPIO
            self.GPIO.setmode(GPIO.BCM)
            self.GPIO.setwarnings(False)

            # Setup pins
            self.GPIO.setup(self.BUTTON_PIN, GPIO.IN, pull_up_down=GPIO.PUD_UP)
            self.GPIO.setup(self.RELAY_PIN, GPIO.OUT, initial=GPIO.LOW)
            self.GPIO.setup(self.LED_PIN, GPIO.OUT, initial=GPIO.LOW)

            log.info("Raspberry Pi GPIO initialized")
        except ImportError:
            log.error("RPi.GPIO not available. Are you on a Raspberry Pi?")
            raise

    def get_hw_info(self) -> str:
        return "RaspberryPi/GPIO"

    def press_button(self):
        """Physical button press detected via GPIO interrupt."""
        log.info("🔘 [GPIO] Physical button pressed")
        self.GPIO.output(self.LED_PIN, self.GPIO.HIGH)
        time.sleep(0.1)
        self.GPIO.output(self.LED_PIN, self.GPIO.LOW)

    def open_relay(self) -> bool:
        """Activate door strike relay for configured duration."""
        try:
            log.info(f"🔓 [GPIO] Opening relay for {self.RELAY_OPEN_DURATION}s")
            self.GPIO.output(self.RELAY_PIN, self.GPIO.HIGH)
            self.GPIO.output(self.LED_PIN, self.GPIO.HIGH)
            time.sleep(self.RELAY_OPEN_DURATION)
            self.GPIO.output(self.RELAY_PIN, self.GPIO.LOW)
            self.GPIO.output(self.LED_PIN, self.GPIO.LOW)
            log.info("🔒 [GPIO] Relay closed")
            return True
        except Exception as e:
            log.error(f"Relay error: {e}")
            return False

    def start_camera(self):
        log.info("📷 [GPIO] Camera would start here (PiCamera2 integration)")

    def stop_camera(self):
        log.info("📷 [GPIO] Camera would stop here")

    def setup_button_callback(self, callback):
        """Register a callback for physical button press events."""
        self.GPIO.add_event_detect(
            self.BUTTON_PIN,
            self.GPIO.FALLING,
            callback=callback,
            bouncetime=300
        )
        log.info("Button callback registered on GPIO 17")

    def cleanup(self):
        """Release GPIO resources."""
        try:
            self.GPIO.cleanup()
            log.info("[GPIO] Cleanup complete")
        except Exception:
            pass


def get_adapter(mode: str):
    """Factory function to get the appropriate hardware adapter."""
    if mode == "pi" or mode == "raspberry":
        return RaspberryPiAdapter()
    else:
        return SimulatorAdapter()
