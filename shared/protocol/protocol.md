# Tiniri WebSocket Protocol (v1)

Endpoint: `ws://<host>:8080/ws` — **JSON text frames**, one object per frame, discriminated by the `t` field.
The server is authoritative: clients send *intent* (inputs), the server simulates at **20 Hz** (50 ms ticks)
and broadcasts the result.

## Conventions

- Coordinates are in **tile units** (floats). Tile `(0,0)` is the top-left; `x` grows right, `y` grows down.
- `tileSize` (32) is only a rendering concern of the client.
- Entity ids are strings: players `p<characterId>`, enemies `e<n>`, projectiles `pr<n>`.
- Unknown / malformed messages are ignored (an `ERROR` is returned for protocol violations).
- Player speed is fixed server-side (4.6 tiles/s, 40 % while blocking, 0 while channeling).

## Connection lifecycle

1. Client obtains a token + characterId through REST (`POST /api/auth/login`, `GET/POST /api/characters`).
2. Client opens `/ws` and must send `AUTH` within **10 s**, otherwise it is disconnected.
3. Server replies `AUTH_OK`; client sends `JOIN_ZONE`; server replies `ZONE_JOINED` then streams `ZONE_SNAPSHOT`s.
4. Warping (stepping on a warp rect) moves the player; the server sends a fresh `ZONE_JOINED` for the new zone.

## Client -> Server

### `AUTH`
```json
{ "t": "AUTH", "token": "<bearer token>", "characterId": 12 }
```

### `JOIN_ZONE`
Enter the world at the character's saved zone. `zone` is optional and only informational (the server decides).
```json
{ "t": "JOIN_ZONE", "zone": "medina_plaza" }
```

### `MOVE_INPUT`
Held movement direction (each axis in `[-1, 1]`; the server normalises). Send on change and at ~10 Hz as a
heartbeat — the server zeroes the input if none arrives for 0.5 s. `seq` increases monotonically and is echoed
back as `ack` in snapshots for client-side reconciliation.
```json
{ "t": "MOVE_INPUT", "seq": 481, "dx": 1, "dy": 0 }
```

### `CAST_SKILL`
| `skill`                  | Meaning                                  | `active` | Notes |
|--------------------------|------------------------------------------|----------|-------|
| `MELEE`                  | Melee hitbox in front of the player      | –        | 0.55 s cooldown, 12 dmg |
| `BLOCK`                  | Raise/lower guard                        | yes      | -75 % damage from the front, drains energy per hit |
| `CHANNEL`                | Start/stop energy channeling             | yes      | Immobile, +24 energy/s, cancelled by moving or taking damage |
| `SKILL_1`..`SKILL_3`     | Mastery skills (projectile / nova / utility) | –    | Cost energy, have cooldowns |

`dx`,`dy` optionally give the aim direction (defaults to facing).
```json
{ "t": "CAST_SKILL", "skill": "SKILL_1", "dx": 1, "dy": 0 }
{ "t": "CAST_SKILL", "skill": "BLOCK", "active": true }
```
Offensive casts (`MELEE`, `SKILL_n`) are rejected with `ERROR SAFE_ZONE` inside safe zones.

### `CHAT_MSG`
Zone chat, max 200 chars, rate-limited (1 message / 0.5 s).
```json
{ "t": "CHAT_MSG", "text": "Salam!" }
```

### `PING`
`{ "t": "PING", "ts": 123 }` -> `{ "t": "PONG", "ts": 123 }`.

## Server -> Client

### `AUTH_OK`
```json
{ "t": "AUTH_OK", "characterId": 12, "name": "Tarik", "faction": "MARRAKECH", "mastery": "SAND",
  "zone": "medina_plaza", "skills": ["SAND_LASH", "DUST_NOVA", "SAND_STEP"] }
```

### `ZONE_JOINED`
Sent on entering a zone (initial join, warp, respawn). The client loads `shared/maps/<zone>.json` to render.
```json
{ "t": "ZONE_JOINED", "zone": "dunes_outskirts", "name": "Dunes Outskirts", "zoneType": "PVP",
  "selfId": "p12", "x": 3.5, "y": 11.0 }
```
`zoneType`: `SAFE` (no player-vs-player damage, offensive casts disabled) or `PVP` (open PvP + roaming enemies).

### `ZONE_SNAPSHOT`
Full authoritative state, 20 per second. Clients interpolate remote entities ~100 ms in the past.
```json
{ "t": "ZONE_SNAPSHOT", "tick": 9001, "time": 1765387000000, "zone": "dunes_outskirts",
  "entities": [
    { "id": "p12", "kind": "PLAYER", "name": "Tarik", "x": 4.1, "y": 11.0, "fx": 1, "fy": 0,
      "hp": 100, "maxHp": 100, "energy": 80, "maxEnergy": 100,
      "blocking": false, "channeling": false, "dead": false, "ack": 481 },
    { "id": "e3", "kind": "ENEMY", "type": "SAND_WRAITH", "name": "Sand Wraith", "x": 20.2, "y": 5.0,
      "fx": -1, "fy": 0, "hp": 60, "maxHp": 60, "dead": false }
  ],
  "projectiles": [ { "id": "pr7", "skill": "SAND_LASH", "x": 6.0, "y": 11.0, "vx": 11, "vy": 0 } ] }
```

### `CAST_SKILL` (broadcast)
Visual cue that an entity cast something (animate swings, novas, dashes).
```json
{ "t": "CAST_SKILL", "entityId": "p12", "skill": "MELEE", "x": 4.1, "y": 11.0, "fx": 1, "fy": 0 }
```

### `CHANNEL_STATE`
```json
{ "t": "CHANNEL_STATE", "entityId": "p12", "active": true, "energy": 42.5 }
```

### `PROJECTILE_SPAWN`
```json
{ "t": "PROJECTILE_SPAWN", "id": "pr7", "ownerId": "p12", "skill": "SAND_LASH",
  "x": 4.5, "y": 11.0, "vx": 11.0, "vy": 0.0, "range": 9.0 }
```

### `DAMAGE_EVENT`
```json
{ "t": "DAMAGE_EVENT", "targetId": "e3", "sourceId": "p12", "amount": 14, "hp": 46, "maxHp": 60,
  "x": 20.2, "y": 5.0, "kind": "PROJECTILE", "blocked": false, "killed": false }
```
`kind`: `MELEE`, `PROJECTILE`, `NOVA`, `ENEMY`.

### `CHAT_MSG` (broadcast)
```json
{ "t": "CHAT_MSG", "fromId": "p12", "from": "Tarik", "text": "Salam!", "zone": "medina_plaza", "time": 1765387000000 }
```
System messages use `fromId: "system"`.

### `ERROR`
```json
{ "t": "ERROR", "code": "SAFE_ZONE", "message": "Combat is disabled in safe zones" }
```
Codes: `BAD_MESSAGE`, `AUTH_REQUIRED`, `AUTH_FAILED`, `NOT_IN_ZONE`, `SAFE_ZONE`, `NO_ENERGY`, `COOLDOWN`, `RATE_LIMIT`.

## Map format (`shared/maps/*.json`)

| Field | Description |
|-------|-------------|
| `id`, `name`, `zoneType` | Identity and `SAFE` / `PVP` rules |
| `tileSize`, `width`, `height` | Grid size |
| `legend` | Per-character tile definition: `name`, `color`, `solid` (collision) |
| `tiles` | `height` strings of `width` characters, each referencing the legend |
| `spawn` | Default spawn `{x,y}` |
| `warps[]` | `{id,x,y,w,h,targetZone,targetX,targetY}` rects (tile units) |
| `enemySpawns[]` | `{type,x,y,roamRadius,count}`; types: `SAND_WRAITH`, `DUNE_SCORPION`, `SANDSTONE_GOLEM` |

Both server (collision, warps, spawns) and client (rendering, local prediction) read these same files.
