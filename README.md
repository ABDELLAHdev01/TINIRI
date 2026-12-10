# Tiniri

A 2D real-time open-world MMORPG with a Moroccan / Amazigh dark-fantasy theme.

- **Client:** Godot 4.6 (.NET / C#) desktop app — `client-godot/`
- **Server:** Java 21, Spring Boot 4.2.0 (Reactor Netty WebSockets), PostgreSQL 17, Redis 7 — `server-java/`
- **Shared data:** maps and the WebSocket protocol — `shared/`

## Prerequisites

- Docker (Docker Desktop / Rancher Desktop) with Compose v2
- Godot 4.6 **.NET** edition and the .NET 8 SDK (for the client)
- JDK 21 (only to run the server outside Docker)

## 1. Boot the backend

```powershell
copy .env.example .env      # then edit secrets (TOKEN_SECRET must be >= 32 chars)
docker compose up -d --build
curl http://localhost:8080/api/health
```

Stop with `docker compose down` (add `-v` to wipe the database).

## 2. Run the Godot 4 C# client

```powershell
cd client-godot
dotnet build                # restores Godot.NET.Sdk 4.6.0 and compiles the C# scripts
```

Then open `client-godot/project.godot` in Godot 4.6 .NET and press **F5**.
(CLI alternative: `godot-mono --path client-godot`.)

On the login screen: register, log in, create a character (pick a city-state faction and a starter mastery:
`SAND`, `EMBER`, `ATLAS_STONE`, `WIND`), then **Play**. The client connects to `ws://localhost:8080/ws`
(change the host field on the login screen for remote servers).

The client reads maps from `shared/maps/` next to the project (`../shared/maps`).

### Controls

| Key | Action |
|-----|--------|
| `W A S D` / arrows | Move |
| `Space` | Melee |
| `Shift` (hold) | Block |
| `C` | Toggle energy channeling (immobile, regenerates energy) |
| `1` `2` `3` | Mastery skills |
| `Enter` | Zone chat (Enter to send, Esc to cancel) |

Medina Plaza is a **safe zone** (no combat). Walk through the east gate to the **Dunes Outskirts**
(PvP + roaming enemies); the west gate leads back.

## Server development

```powershell
cd server-java
./gradlew test compileJava   # unit tests + compile
./gradlew bootRun            # needs Postgres + Redis (e.g. `docker compose up -d postgres redis`)
```

Maps path defaults to `../shared/maps` (`/app/shared/maps` in Docker).

## Layout

```
docker-compose.yml     postgres, redis, server-java
shared/maps/           medina_plaza.json, dunes_outskirts.json
shared/protocol/       protocol.md (WebSocket contract)
server-java/           com.tiniri.mmo — REST auth/characters, /ws, 20 Hz ZoneRoom
client-godot/          Godot 4.6 C# client (Login + GameWorld scenes)
```

See [`shared/protocol/protocol.md`](shared/protocol/protocol.md) for the message contract.
