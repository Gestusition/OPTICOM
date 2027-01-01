"""The whole system: server with database, browsers, and the real panel program.

Needs the demo on localhost:8080, see compose.demo.yaml.
"""
import os
import re
import subprocess
import sys
import uuid
from datetime import datetime, timedelta
from pathlib import Path
from zoneinfo import ZoneInfo

import pytest
from playwright.sync_api import expect

CLIENT = Path(__file__).parent.parent / "device-client" / "device_client.py"


def sign_in(page, name, password):
    page.goto("/")
    page.get_by_label("Username").first.fill(name)
    page.get_by_label("Password").first.fill(password)
    page.get_by_role("button", name="Sign in").click()
    expect(page.get_by_role("heading", name="Doors")).to_be_visible()


@pytest.fixture
def resident(page):
    sign_in(page, "resident1", "password123")
    return page


@pytest.fixture
def panel(context, resident):
    page = context.new_page()
    page.goto("/panel.html")
    expect(page.get_by_text("Ready")).to_be_visible()
    return page


@pytest.fixture
def second_person(browser, base_url):
    context = browser.new_context(base_url=base_url)
    yield context.new_page()
    context.close()


def ring(panel, apartment):
    panel.get_by_role("button", name="Clear").click()
    for digit in apartment:
        panel.get_by_role("button", name=digit, exact=True).click()
    panel.get_by_role("button", name="Ring", exact=True).click()


def test_visitor_rings_and_resident_opens(resident, panel):
    ring(panel, "5")
    expect(panel.get_by_text("Ringing...", exact=True)).to_be_visible()
    alert = resident.get_by_role("alert")
    expect(alert.get_by_text("Main Entrance Panel")).to_be_visible()
    alert.get_by_role("button", name="Open the door").click()
    expect(panel.get_by_text("The door is open")).to_be_visible()
    expect(resident.get_by_text("The door is open")).to_be_visible()
    expect(alert).to_be_hidden()


def test_resident_rejects(resident, panel):
    ring(panel, "5")
    resident.get_by_role("button", name="Reject").click()
    expect(panel.get_by_text("Rejected")).to_be_visible()
    expect(resident.get_by_text("Call rejected")).to_be_visible()


def test_wrong_apartment_and_nobody_there(panel):
    ring(panel, "99")
    expect(panel.get_by_text("There is no such apartment")).to_be_visible()
    ring(panel, "12")  # resident2 has no page open
    expect(panel.get_by_text("nobody has the page open")).to_be_visible()


def test_wrong_password(page):
    page.goto("/")
    page.get_by_label("Username").first.fill("resident1")
    page.get_by_label("Password").first.fill("wrong")
    page.get_by_role("button", name="Sign in").click()
    expect(page.get_by_text("Wrong username or password")).to_be_visible()


def test_session_survives_a_reload_and_ends_with_logout(resident):
    resident.reload()
    expect(resident.get_by_role("heading", name="Doors")).to_be_visible()
    expect(resident.get_by_role("heading", name="Add a resident")).to_be_hidden()
    resident.get_by_role("button", name="Sign out").click()
    resident.reload()
    expect(resident.get_by_role("heading", name="Sign in")).to_be_visible()


def test_admin_adds_a_resident_and_a_real_panel_works(page, second_person):
    sign_in(page, "admin", "admin123")
    unique = uuid.uuid4().hex[:8]
    apartment = str(int(unique[:4], 16) + 1000)
    form = page.locator("#add-user")
    form.get_by_label("Username").fill(f"new-{unique}")
    form.get_by_label("Password").fill("a-long-password")
    form.get_by_label("Apartment").fill(apartment)
    form.get_by_role("button", name="Add").click()
    expect(page.get_by_text(f"Added new-{unique}")).to_be_in_viewport()

    form = page.locator("#add-device")
    form.get_by_label("Device ID").fill(f"BACK-{unique}")
    form.get_by_label("Name", exact=True).fill(f"Back door {unique}")
    form.get_by_role("button", name="Add").click()
    token = page.locator("#device-token code")
    expect(token).to_have_text(re.compile(r"^[\w-]{43}$"))

    sign_in(second_person, f"new-{unique}", "a-long-password")
    env = {**os.environ, "DEVICE_ID": f"BACK-{unique}", "DEVICE_TOKEN": token.inner_text()}
    client = subprocess.Popen(
        [sys.executable, str(CLIENT)], env=env, stdin=subprocess.PIPE, text=True)
    try:
        door = second_person.get_by_role("button", name=f"Open Back door {unique}")
        expect(door).to_be_enabled(timeout=20000)
        client.stdin.write(f"{apartment}\n")
        client.stdin.flush()
        second_person.get_by_role("button", name="Open the door", exact=True).click()
        expect(second_person.get_by_text("The door is open")).to_be_visible(timeout=10000)
    finally:
        client.kill()
        client.wait()
    # Now the panel is gone, and nobody is told that the door opened.
    expect(door).to_be_disabled(timeout=20000)


def test_alarm_reaches_an_open_admin_page(page, second_person):
    sign_in(second_person, "resident1", "password123")
    second_person.on("dialog", lambda dialog: dialog.accept())
    sign_in(page, "admin", "admin123")
    with page.expect_response("**/api/live"):
        pass
    second_person.get_by_role("button", name="Alert the administrator").click()
    expect(second_person.get_by_text("Administrators who see it now: 1")).to_be_visible()
    expect(page.locator("#alarms")).to_contain_text("Apartment 5 (resident1)")


def test_text_from_people_is_not_run_as_code(page):
    sign_in(page, "admin", "admin123")
    form = page.locator("#add-announcement")
    title = f"<img src=x onerror=document.title='hacked'> {uuid.uuid4().hex[:6]}"
    form.get_by_label("Title").fill(title)
    form.get_by_role("button", name="Publish").click()
    expect(page.locator("#announcements").get_by_text(title)).to_be_visible()
    assert page.title() != "hacked"


@pytest.mark.parametrize("width", [320, 390, 1280])
def test_fits_the_screen(resident, width):
    resident.set_viewport_size({"width": width, "height": 800})
    assert resident.evaluate("document.documentElement.scrollWidth <= innerWidth")
    resident.screenshot(path=f"test-results/resident-{width}.png", full_page=True)


def fail_once(page, path, **answer):
    """The next request to this path fails, and every later one works."""
    page.route(path, lambda route: route.fulfill(**answer) if answer else route.abort(), times=1)


def expect_ring(page, panel):
    ring(panel, "5")
    expect(page.get_by_role("alert").get_by_text("Main Entrance Panel")).to_be_visible()
    page.get_by_role("button", name="Reject").click()
    expect(page.get_by_text("Call rejected")).to_be_visible()


@pytest.mark.parametrize("path", ["announcements", "calls?limit=*", "devices"])
def test_ring_is_seen_although_a_list_failed(page, panel, path):
    fail_once(page, f"**/{path}", status=502, body="bad gateway")
    page.reload()
    expect_ring(page, panel)


def test_ring_is_seen_after_the_server_was_away(page, panel):
    fail_once(page, "**/api/users/me")
    page.reload()
    expect_ring(page, panel)


def test_short_problem_of_the_server_does_not_end_the_session(page, panel):
    page.evaluate("""() => {
        const session = JSON.parse(localStorage.opticom);
        localStorage.opticom = JSON.stringify({ ...session, accessToken: 'too old' });
    }""")
    fail_once(page, "**/api/auth/refresh", status=503, body="")
    page.reload()
    expect_ring(page, panel)


def test_times_are_local(browser, base_url, panel):
    ring(panel, "5")
    expect(panel.get_by_text("Ringing...", exact=True)).to_be_visible()
    context = browser.new_context(base_url=base_url, timezone_id="Europe/Istanbul")
    page = context.new_page()
    sign_in(page, "resident1", "password123")
    now = datetime.now(ZoneInfo("Europe/Istanbul"))
    times = {(now - timedelta(minutes=m)).strftime("%H:%M") for m in (0, 1)}
    expect(page.locator("#calls li").first).to_contain_text(re.compile("|".join(times)))
    page.get_by_role("button", name="Reject").click()
    context.close()
