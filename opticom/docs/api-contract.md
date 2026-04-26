# Opticom API Contract

## Authentication

All endpoints require JWT (except login).
Include header: `Authorization: Bearer <token>`

### POST /api/auth/login
```json
// Request
{ "username": "string", "password": "string" }

// Response 200
{ "accessToken": "jwt...", "refreshToken": "jwt...", "userId": "uuid", "username": "string", "role": "string" }
```

### POST /api/auth/refresh
```json
// Request
{ "refreshToken": "jwt..." }

// Response 200
{ "accessToken": "jwt...", "refreshToken": "jwt...", "userId": "uuid", "username": "string", "role": "string" }
```

---

## Users

### GET /api/users/me
```json
// Response 200
{ "id": "uuid", "username": "string", "fullName": "string", "role": "string",
  "buildingId": "uuid", "block": "string", "apartmentNumber": "string", "extension": "string" }
```

### GET /api/users/{id}/calls?limit=20
```json
// Response 200
[{ "id": "uuid", "deviceId": "string", "apartmentNumber": "string",
   "status": "string", "startedAt": "timestamp", "endedAt": "timestamp" }]
```

---

## Devices

### POST /api/devices/{deviceId}/start-call
```json
// Request
{ "apartmentNumber": "5", "callType": "DOORBELL" }

// Response 200
{ "callId": "uuid" }
```

### POST /api/devices/{deviceId}/open-door
```json
// Request
{ "userId": "uuid", "reason": "string?" }

// Response 200
{ "status": "sent", "logId": "uuid" }
```

---

## Buildings

### GET /api/buildings/{buildingId}/contacts
```json
// Response 200
[{ "id": "uuid", "role": "SECURITY|MANAGER|CONCIERGE",
   "displayName": "string", "phoneNumber": "string", "voipExtension": "string" }]
```

### POST /api/buildings/{buildingId}/panic
```json
// Request
{ "userId": "uuid", "location": "string?" }

// Response 200
{ "incidentId": "uuid", "status": "REPORTED", "building": "string" }
```

### GET /api/buildings/{buildingId}/announcements
```json
// Response 200
[{ "id": "uuid", "title": "string", "body": "string", "pinned": false, "createdAt": "timestamp" }]
```

### POST /api/buildings/{buildingId}/announcements (admin only)
```json
// Request
{ "title": "string", "body": "string", "pinned": false }

// Response 201
{ "id": "uuid", "title": "string", "createdAt": "timestamp" }
```

---

## WebSocket — Device Protocol

Endpoint: `ws://host:8080/ws/device`

### Message Envelope
```json
{ "type": "MESSAGE_TYPE", "payload": { ... } }
```

### Device → Backend

| Type | Payload | Description |
|------|---------|-------------|
| `REGISTER` | `{ deviceId, hwInfo }` | Register device on connect |
| `HEARTBEAT` | `{ deviceId }` | Keep-alive (every 30s) |
| `BUTTON_PRESS` | `{ deviceId, apartmentNumber }` | Doorbell button pressed |
| `OPEN_DOOR_ACK` | `{ deviceId, actionId, ok }` | Confirm door opened |

### Backend → Device

| Type | Payload | Description |
|------|---------|-------------|
| `REGISTER_ACK` | `{ status, deviceId }` | Registration confirmed |
| `OPEN_DOOR` | `{ actionId, authorUserId }` | Command to open door |
| `START_CALL` | `{ callId, apartmentNumber }` | Initiate call |
| `PING` | `{}` | Health check |

### Backend → Mobile/Dashboard (Push/WS)

| Type | Payload | Description |
|------|---------|-------------|
| `INCOMING_CALL` | `{ callId, deviceId, apartment }` | Incoming call notification |
| `CALL_ENDED` | `{ callId, outcome }` | Call terminated |
| `PLATE_ALERT` | `{ id, plateText, imageUrl, deviceId }` | ANPR plate detected |
