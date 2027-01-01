"""Door relay, button and light: simulated on a PC, or on a Raspberry Pi."""
import logging
import time

log = logging.getLogger("hardware")
RELAY_SECONDS = 3


class SimulatorAdapter:
    """Shows in the log what the hardware would do."""

    name = "Simulator/PC"

    def __init__(self, relay_seconds=RELAY_SECONDS):
        self.relay_seconds = relay_seconds

    def on_button(self, callback):
        """There is no button. The keyboard of the PC replaces it."""

    def open_door(self):
        """Hold the door open for a moment. Returns True when that worked."""
        log.info("[simulated] Door relay ON")
        time.sleep(self.relay_seconds)
        log.info("[simulated] Door relay OFF")
        return True

    def cleanup(self):
        pass


class RaspberryPiAdapter:
    """Wiring (BCM numbers): button 17 to ground, relay 27 (on = high), light 22."""

    name = "RaspberryPi/GPIO"
    BUTTON, RELAY, LED = 17, 27, 22

    def __init__(self, relay_seconds=RELAY_SECONDS):
        import RPi.GPIO as GPIO  # from rpi-lgpio, see requirements-pi.txt

        self.gpio, self.relay_seconds = GPIO, relay_seconds
        GPIO.setmode(GPIO.BCM)
        GPIO.setup(self.BUTTON, GPIO.IN, pull_up_down=GPIO.PUD_UP)
        GPIO.setup([self.RELAY, self.LED], GPIO.OUT, initial=GPIO.LOW)

    def on_button(self, callback):
        """callback() runs on another thread for every press."""
        self.gpio.add_event_detect(
            self.BUTTON, self.gpio.FALLING, callback=lambda _: callback(), bouncetime=300)

    def open_door(self):
        try:
            self.gpio.output([self.RELAY, self.LED], self.gpio.HIGH)
            time.sleep(self.relay_seconds)
            return True
        except Exception:
            log.exception("The door relay failed")
            return False
        finally:
            # Whatever happens, the door must not stay open.
            self.gpio.output([self.RELAY, self.LED], self.gpio.LOW)

    def cleanup(self):
        self.gpio.output([self.RELAY, self.LED], self.gpio.LOW)
        self.gpio.cleanup()


def get_adapter(mode):
    if mode == "pi":
        return RaspberryPiAdapter()
    if mode == "simulator":
        return SimulatorAdapter()
    raise ValueError(f"Unknown mode '{mode}'. Use simulator or pi.")
