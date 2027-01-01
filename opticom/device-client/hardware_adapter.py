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

    def open_door(self, opened=lambda: None):
        """Hold the door open for a moment. Calls opened() as soon as it is open."""
        log.info("[simulated] Door relay ON")
        opened()
        time.sleep(self.relay_seconds)
        log.info("[simulated] Door relay OFF")

    def close_door(self):
        """Returns True when the relay is off."""
        return True

    def cleanup(self):
        pass


class RaspberryPiAdapter:
    """Wiring (BCM numbers): button 17 to ground, relay 27, light 22.

    relay_on is the level that switches the relay on. With the wrong one the door is
    open all the time, except when it should open.
    """

    name = "RaspberryPi/GPIO"
    BUTTON, RELAY, LED = 17, 27, 22

    def __init__(self, relay_seconds=RELAY_SECONDS, relay_on="high"):
        import RPi.GPIO as GPIO  # the package python3-rpi-lgpio of Raspberry Pi OS

        self.gpio, self.relay_seconds = GPIO, relay_seconds
        GPIO.setmode(GPIO.BCM)
        GPIO.setup(self.BUTTON, GPIO.IN, pull_up_down=GPIO.PUD_UP)
        self.on, self.off = (GPIO.HIGH, GPIO.LOW) if relay_on == "high" else (GPIO.LOW, GPIO.HIGH)
        GPIO.setup(self.RELAY, GPIO.OUT, initial=self.off)
        GPIO.setup(self.LED, GPIO.OUT, initial=GPIO.LOW)

    def on_button(self, callback):
        """callback() runs on another thread for every press."""
        self.gpio.add_event_detect(
            self.BUTTON, self.gpio.FALLING, callback=lambda _: callback(), bouncetime=300)

    def open_door(self, opened=lambda: None):
        try:
            self.gpio.output(self.RELAY, self.on)
            opened()
            self.gpio.output(self.LED, self.gpio.HIGH)
            time.sleep(self.relay_seconds)
        finally:
            # Whatever happens, the door must not stay open. This thread also ends its work
            # when the program is stopped meanwhile.
            self.close_door()

    def close_door(self):
        """Returns True when the relay is off."""
        for _ in range(5):
            try:
                self.gpio.output(self.RELAY, self.off)
                self.gpio.output(self.LED, self.gpio.LOW)
                return True
            except Exception:
                log.exception("The door relay could not be switched off")
                time.sleep(0.1)
        return False

    def cleanup(self):
        self.close_door()
        self.gpio.cleanup()


def get_adapter(mode, relay_on="high"):
    if mode == "pi":
        return RaspberryPiAdapter(relay_on=relay_on)
    if mode == "simulator":
        return SimulatorAdapter()
    raise ValueError(f"Unknown mode '{mode}'. Use simulator or pi.")
