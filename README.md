<img src="opticom/web/public/logo.svg" width="88" alt="">

# OPTICOM

A door intercom without a device in every flat: visitors ring at a panel at the
entrance, residents see it in the browser of their phone and open the door.

<img src="opticom/docs/resident.png" width="300" alt="The page of a resident while somebody rings at the entrance">

It is a working prototype, not a finished product. See [Limits](#limits) before you
connect it to a real door.

## What works

- **Residents** (web page): see and hear that somebody rings and at which door, open or
  reject, open any door of their building, look at past rings, read announcements,
  report an emergency.
- **Administrators**: add residents and door panels, take access away, see who opened
  which door, write announcements, see alarms.
- **Door panel** (Python): a Raspberry Pi with a button and a relay, or a simulator.
- A door counts as open only when its panel confirmed it. Every request is logged, and
  one that is older than 5 seconds does not open the door any more.

```
 phone / computer ── HTTPS ──┐
   (web page)                ├── backend (Kotlin, Spring Boot) ── PostgreSQL
 door panel ── WebSocket ────┘
   (Python, Raspberry Pi)
```

## Try it

You need Docker.

```bash
cd opticom
docker compose -f compose.demo.yaml up --build
```

1. Open <http://localhost:8080> and sign in as `resident1` / `password123`.
2. Open <http://localhost:8080/panel.html> in a second tab: this is the door.
3. Press 5 and "Ring", then open the door in the first tab.

The administrator is `admin` / `admin123`. These users exist in the demo only.

## Real use

```bash
cd opticom
cp .env.example .env      # fill it in: random secrets, your building, first administrator
docker compose up -d
```

- The server listens on this computer only. Put a web server with HTTPS in front,
  for example Caddy, or passwords and panel tokens can be read on the way. It has to pass
  on the address of the visitor (`X-Forwarded-For`), as Caddy does.
- Sign in, then add a panel under "Manage". Its token is shown once.

On the Raspberry Pi:

```bash
cd opticom/device-client
sudo apt remove python3-rpi.gpio && sudo apt install python3-rpi-lgpio
python3 -m venv --system-site-packages venv && venv/bin/pip install -r requirements.txt
DEVICE_ID=FRONT DEVICE_TOKEN=... BACKEND_WS_URL=wss://your.server/ws/device \
  venv/bin/python device_client.py --mode pi --apartment 5
```

Button: GPIO 17 to ground. Relay: GPIO 27, on for 3 seconds. Light: GPIO 22.

**Try the relay before you connect a door.** Many cheap boards switch on with a low level:
then the relay is on all the time, except when it should open. Use `--relay-on low` for them.

When it works, let it start by itself:

1. Copy the folder to `/opt/opticom/device-client`, and repeat the line with `venv` there.
2. Write `DEVICE_ID`, `DEVICE_TOKEN`, `BACKEND_WS_URL`, `DEVICE_APARTMENT` and, if needed,
   `DEVICE_RELAY_ON=low` to `/etc/opticom-panel.env`, one per line, and run
   `sudo chmod 600 /etc/opticom-panel.env`.
3. `sudo useradd -r -G gpio opticom`, then
   `sudo cp opticom-panel.service /etc/systemd/system/` and
   `sudo systemctl enable --now opticom-panel`.

The relay switches off again after an error, and systemd switches it off when the program
was killed. A computer that hangs completely cannot do that: for a real door use a relay
with its own timer. Keep a way to open the door without all this, such as a key:
electricity and internet fail.

## Limits

- **No video or sound.** Residents see that somebody rings, not who it is.
- **The page has to be open.** There are no push messages, so a locked phone does
  not ring. In a background tab it still plays a sound and, when allowed under "Account",
  shows a notification. The panel is told when nobody can see the call.
- The emergency button reaches administrators who have the page open, nobody else.
  It does not replace 112.
- A panel with one button calls one fixed apartment. Two blocks with the same
  apartment numbers need two buildings.

## Development

| Folder in `opticom/` | |
|---|---|
| `web` | web page: React, Tailwind CSS v4, shadcn/ui; `npm ci`, then `npm run dev` next to a running backend |
| `backend` | server, also serves the page; run `npm run build` in `web` first. `mvn verify` needs PostgreSQL, see `src/test/resources/application-test.yml` |
| `device-client` | door panel; `pytest` |
| `e2e` | the whole system in a browser; `pytest` while the demo runs |
| `docs` | [API](opticom/docs/api-contract.md) and a Postman collection |

CI runs everything on every pull request. Pushing a tag such as `v0.0.1` tests,
packages and publishes a release.

## Licence

Apache-2.0, see [LICENSE](LICENSE).
