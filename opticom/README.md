# Opticom — Smart Building Intercom System

Production-ready smart building intercom platform with video calling, door control, ANPR, and building management.

## Architecture

```
┌──────────────┐     ┌──────────────┐     ┌──────────────┐
│  Mobile App  │     │  Dashboard   │     │ Device Client │
│  (Android)   │     │   (React)    │     │   (Python)    │
└──────┬───────┘     └──────┬───────┘     └──────┬───────┘
       │                    │                     │
       └────────────┬───────┘─────────────────────┘
                    │
            ┌───────▼───────┐
            │    Backend    │
            │ (Kotlin/      │
            │  Spring Boot) │
            └───────┬───────┘
                    │
       ┌────────────┼────────────┐
       │            │            │
  ┌────▼────┐  ┌────▼────┐  ┌───▼────┐
  │Postgres │  │  Janus  │  │  ANPR  │
  │   DB    │  │ (WebRTC)│  │(YOLOv8)│
  └─────────┘  └─────────┘  └────────┘
```

## Components

| Component | Path | Technology |
|-----------|------|-----------|
| Backend | `backend/` | Kotlin + Spring Boot 3 |
| Device Client | `device-client/` | Python 3.11 |
| Mobile App | `mobile-app/` | Android (Kotlin) |
| Dashboard | `dashboard/` | React + TypeScript |
| ANPR | `anpr/` | Python (YOLOv8 + EasyOCR) |
| Infrastructure | `infra/` | Docker Compose |

## Quick Start

```bash
# 1. Start infrastructure
cd infra
docker-compose up -d

# 2. Backend starts automatically via Docker
# Or run locally:
cd backend
./mvnw spring-boot:run

# 3. Run device client simulator
cd device-client
pip install -r requirements.txt
python device_client.py
```

## API Documentation

See [docs/api-contract.md](docs/api-contract.md) for the full REST + WebSocket API specification.

## License

Proprietary — All rights reserved.
