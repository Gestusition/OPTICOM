# OPTICOM

A door intercom without a device in every flat: visitors ring at a panel at the
entrance, residents see it in the browser of their phone and open the door.

<img src="opticom/docs/resident.png" width="300" alt="The page of a resident while somebody rings at the entrance">

It is a working prototype, not a finished product. See [Limits](#limits) before you
connect it to a real door.

## What works

- **Residents** (web page): see who rings at which door, open or reject,
  open any door of their building, read announcements, report an emergency.
- **Administrators**: add residents and door panels, write announcements, see alarms.
- **Door panel** (Python): a Raspberry Pi with a button and a relay, or a simulator.
- A door counts as open only when its panel confirmed it. Every request is logged.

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
  for example Caddy, or passwords and panel tokens can be read on the way.
- Sign in, then add a panel under "Add a door panel". Its token is shown once.

On the Raspberry Pi:

```bash
cd opticom/device-client
python3 -m venv venv && venv/bin/pip install -r requirements-pi.txt
DEVICE_ID=FRONT DEVICE_TOKEN=... BACKEND_WS_URL=wss://your.server/ws/device \
  venv/bin/python device_client.py --mode pi --apartment 5
```

Button: GPIO 17 to ground. Relay: GPIO 27, on for 3 seconds. Light: GPIO 22. The
relay switches off again also after an error. Keep a way to open the door without
it, such as a key: electricity and internet fail.

## Limits

- **No video or sound.** Residents see that somebody rings, not who it is.
- **The page has to be open.** There are no push messages, so a locked phone does
  not ring. The panel is told when nobody can see the call.
- The emergency button reaches administrators who have the page open, nobody else.
  It does not replace 112.
- A panel with one button calls one fixed apartment. Two blocks with the same
  apartment numbers need two buildings.
- Wrong passwords are not slowed down. Limit `/api/auth/login` in the web server.

## Development

| Folder in `opticom/` | |
|---|---|
| `backend` | server and web page; `mvn verify` needs PostgreSQL, see `src/test/resources/application-test.yml` |
| `device-client` | door panel; `pytest` |
| `e2e` | the whole system in a browser; `pytest` while the demo runs |
| `docs` | [API](opticom/docs/api-contract.md) and a Postman collection |

CI runs everything on every pull request. Pushing a tag such as `v0.0.1` tests,
packages and publishes a release.

## Licence

Apache-2.0, see [LICENSE](LICENSE).
