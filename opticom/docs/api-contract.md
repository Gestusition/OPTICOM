# Opticom API

Every request except login, refresh and the health check needs
`Authorization: Bearer <accessToken>`. Users see their own building only; anything
else answers `404`. Errors look like `{ "error": "text" }`.

## Sign in

| Request | Body | Answer |
|---|---|---|
| `POST /api/auth/login` | `{ username, password }` | `{ accessToken, refreshToken, userId, username, role }` |
| `POST /api/auth/refresh` | `{ refreshToken }` | the same |

An access token is valid for 15 minutes, a refresh token for 7 days.

## Users

| Request | Who | Body / answer |
|---|---|---|
| `GET /api/users/me` | everybody | `{ id, username, fullName, role, buildingId, buildingName, block, apartmentNumber, extension }` |
| `POST /api/users` | admin | `{ username, password, fullName?, block?, apartmentNumber }` → `201 { id, username }` |
| `GET /api/users/{id}/calls?limit=20` | that user, admin | `[{ id, deviceId, apartmentNumber, status, startedAt, endedAt }]` |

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
| `GET /api/devices` | everybody | `[{ deviceId, name, online, lastSeen }]` |
| `POST /api/devices` | admin | `{ deviceId, name? }` → `201 { deviceId, token }` |
| `POST /api/devices/{deviceId}/token` | admin | new token; the old one stops working |
| `POST /api/devices/{deviceId}/open-door` | everybody | `{ reason? }` → `202 { status: "SENT", logId }` or `503` when offline |
| `GET /api/devices/{deviceId}/open-door/{logId}` | everybody | `{ status, logId }` |
| `POST /api/devices/{deviceId}/start-call` | everybody | `{ apartmentNumber }` → `{ callId, notified }` |

`SENT` means that the panel got the order. Only `OPENED` means that it opened the
door. The others are `FAILED` and `OFFLINE`.

## Buildings

All below `/api/buildings/{buildingId}`.

| Request | Who | Body / answer |
|---|---|---|
| `GET /contacts` | everybody | `[{ id, role, displayName, phoneNumber, voipExtension }]` |
| `GET /announcements` | everybody | `[{ id, title, body, pinned, createdAt }]` |
| `POST /announcements` | admin | `{ title, body?, pinned? }` → `201` |
| `POST /panic` | everybody | `{ location? }` → `201 { incidentId, status: "RECORDED", notified, warning? }` |
| `GET /incidents` | admin | `[{ id, location, createdAt, username, apartmentNumber }]` |

## Panels

WebSocket on `/ws/device`. Every message is `{ "type": "...", "payload": { } }`.
The first one has to be `REGISTER`; a wrong token closes the connection with 1008.

| Panel → server | Payload |
|---|---|
| `REGISTER` | `{ deviceId, token, hwInfo? }` |
| `HEARTBEAT` | every 30 seconds; after 90 seconds of silence a panel counts as offline |
| `BUTTON_PRESS` | `{ apartmentNumber }` |
| `OPEN_DOOR_ACK` | `{ actionId, ok }` |

| Server → panel | Payload |
|---|---|
| `REGISTER_ACK` | `{ status, deviceId }` |
| `OPEN_DOOR` | `{ actionId }` |
| `CALL_INITIATED` | `{ callId, apartmentNumber, notified }` |
| `CALL_FAILED` | `{ apartmentNumber, reason }` |
| `CALL_ANSWERED`, `CALL_REJECTED` | `{ callId }` |
