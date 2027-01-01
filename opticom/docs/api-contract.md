# Opticom API

Every request except login, refresh and the health check needs
`Authorization: Bearer <accessToken>`. Users see their own building only; anything
else answers `404`. Errors look like `{ "error": "text" }`.

## Sign in

| Request | Body | Answer |
|---|---|---|
| `POST /api/auth/login` | `{ username, password }` | `{ accessToken, refreshToken, userId, username, role }` |
| `POST /api/auth/refresh` | `{ refreshToken }` | the same |

An access token is valid for 15 minutes, a refresh token for 7 days. 90 days after the
password was entered, it has to be entered again. After 10 wrong passwords for one name
from one address, sign in answers `429` for 15 minutes.

## Users

| Request | Who | Body / answer |
|---|---|---|
| `GET /api/users/me` | everybody | `{ id, username, fullName, role, buildingId, buildingName, block, apartmentNumber, extension }` |
| `POST /api/users/me/password` | everybody | `{ oldPassword, newPassword }` → a new session like after login; all others end |
| `GET /api/users` | admin | `[{ id, username, fullName, role, apartmentNumber, disabled }]` |
| `PUT /api/users/{id}` | admin | `{ fullName?, apartmentNumber?, role?, disabled?, password? }`; only what is given changes |
| `POST /api/users` | admin | `{ username, password, fullName?, block?, apartmentNumber }` → `201 { id, username }` |
| `GET /api/users/{id}/calls?limit=20` | that user, admin | `[{ id, deviceId, apartmentNumber, status, startedAt, endedAt }]` |

`disabled: true` takes the access away at once: every session of that person ends, and the
apartment does not ring for them. The same happens to the sessions after a new password.
Administrators cannot take away their own access.

Times are in UTC, like `2027-01-01T12:00:00Z`.

Call status: `INITIATED`, `ANSWERED`, `REJECTED` or `MISSED` (after one minute).

## Live

| Request | Answer |
|---|---|
| `GET /api/live` | `{ ringing: [{ id, deviceId, deviceName }], alarms: [...] }` |
| `POST /api/calls/{id}/answer`, `/reject` | `{ id, status }`, or `409` when somebody was faster |

The page asks `/api/live` every 2 seconds. This is also how the server knows who
would notice a call: `notified` counts people who asked in the last 10 seconds.

## Doors

| Request | Who | Body / answer |
|---|---|---|
| `GET /api/devices` | everybody | `[{ deviceId, name, online, lastSeen, stuck }]` |
| `POST /api/devices` | admin | `{ deviceId, name? }` → `201 { deviceId, token }` |
| `POST /api/devices/{deviceId}/token` | admin | new token; the old one stops working |
| `POST /api/devices/{deviceId}/open-door` | everybody | `{ reason? }` → `202 { status: "SENT", logId }` `503` when offline, or `429` after 20 in a minute |
| `GET /api/devices/{deviceId}/open-door/{logId}` | everybody | `{ status, logId }` |

| Status | |
|---|---|
| `SENT` | the panel was asked |
| `OPENING` | the panel got the order |
| `OPENED` | the panel switched the relay on; only now the door is open |
| `FAILED` | the relay did not work |
| `EXPIRED` | the panel was not ready within 5 seconds, the door stays closed |
| `OFFLINE` | the panel was not connected |

`stuck: true` means that the panel cannot switch its relay off: the door may be open.

## Buildings

All below `/api/buildings/{buildingId}`.

| Request | Who | Body / answer |
|---|---|---|
| `GET /contacts` | everybody | `[{ id, role, displayName, phoneNumber, voipExtension }]` |
| `GET /announcements` | everybody | `[{ id, title, body, pinned, createdAt }]` |
| `POST /announcements` | admin | `{ title, body?, pinned? }` → `201` |
| `POST /panic` | everybody | `{ location? }` → `201 { incidentId, status: "RECORDED", notified, warning? }` |
| `GET /door-log` | admin | the last 50 requests: `[{ id, deviceName, username, apartmentNumber, time, result }]` |
| `GET /incidents` | admin | `[{ id, location, createdAt, username, apartmentNumber }]` |

## Panels

WebSocket on `/ws/device`. Every message is `{ "type": "...", "payload": { } }`.
The first one has to be `REGISTER`; a wrong token closes the connection with 1008,
and so do 10 seconds without `REGISTER`. 4000 means that another panel connected with the
same token.

Opening a door takes two steps, so that a request that hung in the network cannot open it
later: the server sends `DOOR_REQUESTED`, the panel answers `DOOR_READY`, and only when the
request is younger than 5 seconds the server sends `OPEN_DOOR`. The panel opens only for an
order that it asked for in the last 5 seconds, and only once.

| Panel → server | Payload |
|---|---|
| `REGISTER` | `{ deviceId, token, hwInfo? }` |
| `HEARTBEAT` | every 30 seconds; after 90 seconds of silence a panel counts as offline |
| `BUTTON_PRESS` | `{ apartmentNumber }` |
| `DOOR_READY` | `{ actionId }` |
| `OPEN_DOOR_ACK` | `{ actionId, ok }` as soon as the relay is on; repeated after a lost connection |
| `DOOR_STUCK` | `{ stuck }` |

| Server → panel | Payload |
|---|---|
| `REGISTER_ACK` | `{ status, deviceId }` |
| `DOOR_REQUESTED`, `OPEN_DOOR`, `DOOR_EXPIRED` | `{ actionId }` |
| `CALL_INITIATED` | `{ callId, apartmentNumber, notified }` |
| `CALL_FAILED` | `{ apartmentNumber, reason }` |
| `CALL_ANSWERED`, `CALL_REJECTED` | `{ callId }` |
