package com.tiniri.mmo.world;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Random;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.Consumer;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Authoritative simulation of one zone at 20 Hz. All mutable state is confined to the thread that calls
 * {@link #tick()}; other threads interact only through the thread-safe command methods
 * ({@link #join}, {@link #leave}, {@link #input}, {@link #cast}, {@link #chat}).
 */
public final class ZoneRoom {

    public static final int TICK_HZ = 20;
    public static final double DT = 1.0 / TICK_HZ;
    public static final double PLAYER_SPEED = 4.6;
    public static final double BLOCK_SPEED_FACTOR = 0.4;
    public static final int MELEE_DAMAGE = 12;

    static final double MELEE_REACH = 0.9;
    static final double MELEE_RADIUS = 1.0;
    static final int MELEE_COOLDOWN_TICKS = 11;
    static final double CHANNEL_REGEN_PER_SEC = 24;
    static final double PASSIVE_REGEN_PER_SEC = 5;
    static final double BLOCK_FRONT_REDUCTION = 0.25;
    static final double GUARD_FACTOR = 0.4;
    static final int INPUT_TIMEOUT_TICKS = 10;
    static final int PLAYER_RESPAWN_TICKS = 60;
    static final int ENEMY_RESPAWN_TICKS = 200;
    static final int ENEMY_ATTACK_COOLDOWN_TICKS = 24;
    static final int CHAT_COOLDOWN_TICKS = 10;
    static final int MAX_CHAT_LENGTH = 200;

    private static final Logger log = LoggerFactory.getLogger(ZoneRoom.class);

    private final GameMap map;
    private final RoomHooks hooks;
    private final Random rng;
    private final Queue<Runnable> commands = new ConcurrentLinkedQueue<>();
    private final Map<String, PlayerEntity> players = new java.util.LinkedHashMap<>();
    private final List<EnemyEntity> enemies = new ArrayList<>();
    private final List<Projectile> projectiles = new ArrayList<>();
    private long tick;
    private long nextProjectileId = 1;

    public ZoneRoom(GameMap map, RoomHooks hooks, long seed) {
        this.map = map;
        this.hooks = hooks;
        this.rng = new Random(seed);
        spawnEnemies();
    }

    public GameMap map() {
        return map;
    }

    // ---------------------------------------------------------------- thread-safe commands

    public void join(PlayerEntity p, double x, double y) {
        commands.add(() -> {
            if (p.disconnected) {
                return;
            }
            p.zoneId = map.id();
            p.x = x;
            p.y = y;
            p.inputX = 0;
            p.inputY = 0;
            p.inputTick = tick;
            p.blocking = false;
            p.channeling = false;
            players.put(p.id, p);
            send(p, Messages.of("t", "ZONE_JOINED", "zone", map.id(), "name", map.name(),
                    "zoneType", map.zoneType().name(), "selfId", p.id,
                    "x", Messages.r3(x), "y", Messages.r3(y)));
            hooks.joined(p);
        });
    }

    public void leave(PlayerEntity p) {
        commands.add(() -> {
            if (players.remove(p.id) != null) {
                stopChannel(p);
                hooks.left(p);
            }
        });
    }

    public void input(String entityId, long seq, double dx, double dy) {
        commands.add(() -> applyInput(entityId, seq, dx, dy));
    }

    private void applyInput(String entityId, long seq, double rawDx, double rawDy) {
        PlayerEntity p = players.get(entityId);
        if (p == null || seq < p.lastSeq || !Double.isFinite(rawDx) || !Double.isFinite(rawDy)) {
            return;
        }
        double dx = rawDx;
        double dy = rawDy;
        double len = Math.hypot(dx, dy);
        if (len > 1) {
            dx /= len;
            dy /= len;
        }
        p.lastSeq = seq;
        p.inputX = dx;
        p.inputY = dy;
        p.inputTick = tick;
        if (dx != 0 || dy != 0) {
            if (p.channeling) {
                stopChannel(p);
            }
            double l = Math.hypot(dx, dy);
            p.fx = dx / l;
            p.fy = dy / l;
        }
    }

    public void cast(String entityId, String skill, boolean active, double aimX, double aimY) {
        commands.add(() -> {
            PlayerEntity p = players.get(entityId);
            if (p == null) {
                return;
            }
            if (p.dead) {
                return;
            }
            handleCast(p, skill == null ? "" : skill, active, aimX, aimY);
        });
    }

    public void chat(String entityId, String text) {
        commands.add(() -> {
            PlayerEntity p = players.get(entityId);
            if (p == null || text == null) {
                return;
            }
            if (tick - p.lastChatTick < CHAT_COOLDOWN_TICKS) {
                send(p, Messages.error("RATE_LIMIT", "You are chatting too fast"));
                return;
            }
            String clean = text.replaceAll("\\p{Cntrl}", " ").strip();
            if (clean.length() > MAX_CHAT_LENGTH) {
                clean = clean.substring(0, MAX_CHAT_LENGTH);
            }
            if (clean.isEmpty()) {
                return;
            }
            p.lastChatTick = tick;
            broadcast(Messages.of("t", "CHAT_MSG", "fromId", p.id, "from", p.name, "text", clean,
                    "zone", map.id(), "time", System.currentTimeMillis()));
        });
    }

    // ---------------------------------------------------------------- tick

    public void tick() {
        tick++;
        Runnable c;
        while ((c = commands.poll()) != null) {
            try {
                c.run();
            } catch (RuntimeException e) {
                log.warn("Command failed in zone {}", map.id(), e);
            }
        }
        updatePlayers();
        updateEnemies();
        updateProjectiles();
        broadcastSnapshot();
    }

    // package-private accessors for tests
    long tickCount() {
        return tick;
    }

    PlayerEntity player(String id) {
        return players.get(id);
    }

    List<EnemyEntity> enemies() {
        return enemies;
    }

    List<Projectile> projectiles() {
        return projectiles;
    }

    // ---------------------------------------------------------------- players

    private void updatePlayers() {
        for (PlayerEntity p : List.copyOf(players.values())) {
            if (p.dead) {
                if (tick >= p.respawnTick) {
                    players.remove(p.id);
                    p.dead = false;
                    p.hp = p.maxHp;
                    p.energy = p.maxEnergy;
                    hooks.respawn(p);
                }
                continue;
            }
            if (p.channeling) {
                p.energy = Math.min(p.maxEnergy, p.energy + CHANNEL_REGEN_PER_SEC * DT);
                if (p.energy >= p.maxEnergy) {
                    stopChannel(p);
                }
            } else {
                p.energy = Math.min(p.maxEnergy, p.energy + PASSIVE_REGEN_PER_SEC * DT);
            }
            if (tick - p.inputTick > INPUT_TIMEOUT_TICKS) {
                p.inputX = 0;
                p.inputY = 0;
            }
            if (!p.channeling && (p.inputX != 0 || p.inputY != 0)) {
                double speed = PLAYER_SPEED * (p.blocking ? BLOCK_SPEED_FACTOR : 1.0);
                moveWithCollision(p, p.inputX * speed * DT, p.inputY * speed * DT);
            }
            for (Warp w : map.warps()) {
                if (w.contains(p.x, p.y)) {
                    players.remove(p.id);
                    stopChannel(p);
                    p.zoneId = w.targetZone();
                    p.x = w.targetX();
                    p.y = w.targetY();
                    hooks.transfer(p, w.targetZone(), w.targetX(), w.targetY());
                    break;
                }
            }
        }
    }

    private void moveWithCollision(Entity e, double dx, double dy) {
        double nx = e.x + dx;
        if (!map.collides(nx, e.y, e.radius)) {
            e.x = nx;
        }
        double ny = e.y + dy;
        if (!map.collides(e.x, ny, e.radius)) {
            e.y = ny;
        }
    }

    private void handleCast(PlayerEntity p, String skill, boolean active, double aimX, double aimY) {
        switch (skill) {
            case "BLOCK" -> {
                if (active) {
                    stopChannel(p);
                }
                p.blocking = active;
            }
            case "CHANNEL" -> {
                if (active) {
                    startChannel(p);
                } else {
                    stopChannel(p);
                }
            }
            case "MELEE", "SKILL_1", "SKILL_2", "SKILL_3" -> {
                if (map.zoneType() == ZoneType.SAFE) {
                    send(p, Messages.error("SAFE_ZONE", "Combat is disabled in safe zones"));
                    return;
                }
                if (p.blocking) {
                    return;
                }
                applyAim(p, aimX, aimY);
                if (skill.equals("MELEE")) {
                    melee(p);
                } else {
                    castSkill(p, skill.charAt(skill.length() - 1) - '1');
                }
            }
            default -> send(p, Messages.error("BAD_MESSAGE", "Unknown skill " + skill));
        }
    }

    private void applyAim(PlayerEntity p, double ax, double ay) {
        double len = Math.hypot(ax, ay);
        if (Double.isFinite(len) && len > 1e-6) {
            p.fx = ax / len;
            p.fy = ay / len;
        }
    }

    private void startChannel(PlayerEntity p) {
        if (p.channeling || p.blocking || p.energy >= p.maxEnergy) {
            return;
        }
        p.channeling = true;
        p.inputX = 0;
        p.inputY = 0;
        broadcast(Messages.of("t", "CHANNEL_STATE", "entityId", p.id, "active", true,
                "energy", Messages.r3(p.energy)));
    }

    private void stopChannel(PlayerEntity p) {
        if (!p.channeling) {
            return;
        }
        p.channeling = false;
        broadcast(Messages.of("t", "CHANNEL_STATE", "entityId", p.id, "active", false,
                "energy", Messages.r3(p.energy)));
    }

    private void melee(PlayerEntity p) {
        if (tick < p.meleeReadyTick) {
            return;
        }
        p.meleeReadyTick = tick + MELEE_COOLDOWN_TICKS;
        stopChannel(p);
        broadcastCast(p, "MELEE");
        double cx = p.x + p.fx * MELEE_REACH;
        double cy = p.y + p.fy * MELEE_REACH;
        for (Entity t : hostiles(p)) {
            if (Math.hypot(t.x - cx, t.y - cy) <= MELEE_RADIUS + t.radius) {
                applyDamage(p, t, MELEE_DAMAGE, "MELEE");
            }
        }
    }

    private void castSkill(PlayerEntity p, int index) {
        SkillDef def = SkillDef.forMastery(p.mastery)[index];
        if (tick < p.skillReadyTick.getOrDefault(def.id(), 0L)) {
            send(p, Messages.error("COOLDOWN", def.name() + " is on cooldown"));
            return;
        }
        if (p.energy < def.energyCost()) {
            send(p, Messages.error("NO_ENERGY", "Not enough energy for " + def.name()));
            return;
        }
        stopChannel(p);
        p.energy -= def.energyCost();
        p.skillReadyTick.put(def.id(), tick + (long) Math.ceil(def.cooldownSec() * TICK_HZ));
        broadcastCast(p, def.id());
        switch (def.kind()) {
            case PROJECTILE -> spawnProjectile(p, def);
            case NOVA -> {
                for (Entity t : hostiles(p)) {
                    if (Math.hypot(t.x - p.x, t.y - p.y) <= def.radius() + t.radius) {
                        applyDamage(p, t, def.damage(), "NOVA");
                    }
                }
            }
            case DASH -> {
                double travelled = 0;
                while (travelled < def.range()) {
                    double nx = p.x + p.fx * 0.25;
                    double ny = p.y + p.fy * 0.25;
                    if (map.collides(nx, ny, p.radius)) {
                        break;
                    }
                    p.x = nx;
                    p.y = ny;
                    travelled += 0.25;
                }
            }
            case GUARD -> p.guardUntilTick = tick + (long) Math.ceil(def.duration() * TICK_HZ);
        }
    }

    // ---------------------------------------------------------------- projectiles

    private void spawnProjectile(PlayerEntity p, SkillDef def) {
        double vx = p.fx * def.speed();
        double vy = p.fy * def.speed();
        Projectile pr = new Projectile("pr" + nextProjectileId++, p, def,
                p.x + p.fx * 0.5, p.y + p.fy * 0.5, vx, vy);
        projectiles.add(pr);
        broadcast(Messages.of("t", "PROJECTILE_SPAWN", "id", pr.id, "ownerId", p.id, "skill", def.id(),
                "x", Messages.r3(pr.x), "y", Messages.r3(pr.y), "vx", Messages.r3(vx), "vy", Messages.r3(vy),
                "range", def.range()));
    }

    private void updateProjectiles() {
        for (var it = projectiles.iterator(); it.hasNext(); ) {
            Projectile pr = it.next();
            double dist = pr.skill.speed() * DT;
            int steps = Math.max(1, (int) Math.ceil(dist / 0.2));
            boolean done = false;
            for (int i = 0; i < steps && !done; i++) {
                pr.x += pr.vx * DT / steps;
                pr.y += pr.vy * DT / steps;
                pr.remaining -= dist / steps;
                if (map.isSolid((int) Math.floor(pr.x), (int) Math.floor(pr.y)) || pr.remaining <= 0) {
                    done = true;
                    break;
                }
                for (Entity t : hostiles(pr.owner)) {
                    if (Math.hypot(t.x - pr.x, t.y - pr.y) <= t.radius + pr.radius) {
                        applyDamage(pr.owner, t, pr.skill.damage(), "PROJECTILE");
                        done = true;
                        break;
                    }
                }
            }
            if (done) {
                it.remove();
            }
        }
    }

    // ---------------------------------------------------------------- combat

    /** Living entities the source may damage: enemies, plus other players in PvP zones. */
    private List<Entity> hostiles(Entity source) {
        List<Entity> out = new ArrayList<>();
        for (EnemyEntity e : enemies) {
            if (!e.dead && e != source) {
                out.add(e);
            }
        }
        if (map.zoneType() == ZoneType.PVP && source instanceof PlayerEntity) {
            for (PlayerEntity p : players.values()) {
                if (!p.dead && p != source) {
                    out.add(p);
                }
            }
        }
        return out;
    }

    private void applyDamage(Entity source, Entity target, int raw, String kind) {
        if (target.dead || raw <= 0) {
            return;
        }
        double amount = raw;
        boolean blocked = false;
        if (target instanceof PlayerEntity tp) {
            if (map.zoneType() == ZoneType.SAFE) {
                return;
            }
            if (tp.guardUntilTick > tick) {
                amount *= GUARD_FACTOR;
            }
            if (tp.blocking && facesSource(tp, source)) {
                int cost = (int) Math.ceil(raw * 0.25);
                if (tp.energy >= cost) {
                    tp.energy -= cost;
                    amount *= BLOCK_FRONT_REDUCTION;
                    blocked = true;
                } else {
                    tp.blocking = false;
                }
            }
            stopChannel(tp);
        }
        int dmg = Math.max(1, (int) Math.round(amount));
        target.hp = Math.max(0, target.hp - dmg);
        boolean killed = target.hp == 0;
        broadcast(Messages.of("t", "DAMAGE_EVENT", "targetId", target.id, "sourceId", source.id,
                "amount", dmg, "hp", target.hp, "maxHp", target.maxHp,
                "x", Messages.r3(target.x), "y", Messages.r3(target.y),
                "kind", kind, "blocked", blocked, "killed", killed));
        if (killed) {
            onKilled(source, target);
        }
    }

    private boolean facesSource(PlayerEntity target, Entity source) {
        double dx = source.x - target.x;
        double dy = source.y - target.y;
        double len = Math.hypot(dx, dy);
        if (len < 1e-6) {
            return true;
        }
        return (dx / len) * target.fx + (dy / len) * target.fy > 0;
    }

    private void onKilled(Entity source, Entity target) {
        target.dead = true;
        if (target instanceof PlayerEntity tp) {
            tp.respawnTick = tick + PLAYER_RESPAWN_TICKS;
            tp.blocking = false;
            tp.inputX = 0;
            tp.inputY = 0;
            send(tp, Messages.of("t", "CHAT_MSG", "fromId", "system", "from", "System",
                    "text", "You were slain by " + source.name + ". Respawning...",
                    "zone", map.id(), "time", System.currentTimeMillis()));
            if (source instanceof PlayerEntity sp) {
                grantXp(sp, 30);
            }
        } else if (target instanceof EnemyEntity te) {
            te.respawnTick = tick + ENEMY_RESPAWN_TICKS;
            if (source instanceof PlayerEntity sp) {
                grantXp(sp, te.type.xpReward);
            }
        }
    }

    private void grantXp(PlayerEntity p, int amount) {
        p.xp += amount;
        while (p.xp >= p.level * 100L) {
            p.xp -= p.level * 100L;
            p.level++;
            p.maxHp += 10;
            p.hp = p.maxHp;
        }
        hooks.progressed(p);
    }

    // ---------------------------------------------------------------- enemies

    private void spawnEnemies() {
        int n = 1;
        for (EnemySpawn s : map.enemySpawns()) {
            for (int i = 0; i < s.count(); i++) {
                double x = s.x();
                double y = s.y();
                for (int attempt = 0; attempt < 20; attempt++) {
                    double ax = s.x() + (rng.nextDouble() * 2 - 1) * Math.min(1.5, s.roamRadius());
                    double ay = s.y() + (rng.nextDouble() * 2 - 1) * Math.min(1.5, s.roamRadius());
                    if (!map.collides(ax, ay, 0.4)) {
                        x = ax;
                        y = ay;
                        break;
                    }
                }
                enemies.add(new EnemyEntity("e" + n++, EnemyType.valueOf(s.type()), x, y, s.roamRadius()));
            }
        }
    }

    private void updateEnemies() {
        for (EnemyEntity e : enemies) {
            if (e.dead) {
                if (tick >= e.respawnTick) {
                    e.dead = false;
                    e.hp = e.maxHp;
                    e.x = e.homeX;
                    e.y = e.homeY;
                }
                continue;
            }
            PlayerEntity target = nearestPlayer(e);
            if (target != null) {
                double d = Math.hypot(target.x - e.x, target.y - e.y);
                e.fx = (target.x - e.x) / Math.max(d, 1e-6);
                e.fy = (target.y - e.y) / Math.max(d, 1e-6);
                if (d <= e.radius + target.radius + 0.6) {
                    if (tick >= e.attackReadyTick) {
                        e.attackReadyTick = tick + ENEMY_ATTACK_COOLDOWN_TICKS;
                        broadcastCast(e, "ENEMY_ATTACK");
                        applyDamage(e, target, e.type.damage, "ENEMY");
                    }
                } else {
                    stepToward(e, target.x, target.y, e.type.speed);
                }
            } else {
                wander(e);
            }
        }
    }

    private PlayerEntity nearestPlayer(EnemyEntity e) {
        PlayerEntity best = null;
        double bestDist = e.type.aggroRange;
        for (PlayerEntity p : players.values()) {
            if (p.dead) {
                continue;
            }
            // Leash: never chase targets far outside the roaming territory.
            if (Math.hypot(p.x - e.homeX, p.y - e.homeY) > e.roamRadius + e.type.aggroRange + 4) {
                continue;
            }
            double d = Math.hypot(p.x - e.x, p.y - e.y);
            if (d <= bestDist) {
                bestDist = d;
                best = p;
            }
        }
        return best;
    }

    private void wander(EnemyEntity e) {
        if (Math.hypot(e.x - e.homeX, e.y - e.homeY) > e.roamRadius + 1) {
            e.wanderX = e.homeX;
            e.wanderY = e.homeY;
        } else if (tick >= e.nextWanderTick) {
            double angle = rng.nextDouble() * Math.PI * 2;
            double r = rng.nextDouble() * e.roamRadius;
            e.wanderX = e.homeX + Math.cos(angle) * r;
            e.wanderY = e.homeY + Math.sin(angle) * r;
            e.nextWanderTick = tick + 30 + rng.nextInt(50);
        }
        if (Math.hypot(e.wanderX - e.x, e.wanderY - e.y) > 0.15) {
            if (!stepToward(e, e.wanderX, e.wanderY, e.type.speed * 0.5)) {
                e.nextWanderTick = tick;
            }
        }
    }

    private boolean stepToward(Entity e, double tx, double ty, double speed) {
        double dx = tx - e.x;
        double dy = ty - e.y;
        double d = Math.hypot(dx, dy);
        if (d < 1e-6) {
            return false;
        }
        double step = Math.min(d, speed * DT);
        e.fx = dx / d;
        e.fy = dy / d;
        double ox = e.x;
        double oy = e.y;
        moveWithCollision(e, e.fx * step, e.fy * step);
        return Math.abs(e.x - ox) + Math.abs(e.y - oy) > 1e-6;
    }

    // ---------------------------------------------------------------- output

    private void broadcastCast(Entity e, String skill) {
        broadcast(Messages.of("t", "CAST_SKILL", "entityId", e.id, "skill", skill,
                "x", Messages.r3(e.x), "y", Messages.r3(e.y), "fx", Messages.r3(e.fx), "fy", Messages.r3(e.fy)));
    }

    private void broadcastSnapshot() {
        if (players.isEmpty()) {
            return;
        }
        List<Map<String, Object>> entities = new ArrayList<>();
        for (PlayerEntity p : players.values()) {
            Map<String, Object> m = baseEntity(p);
            m.put("level", p.level);
            m.put("energy", Messages.r3(p.energy));
            m.put("maxEnergy", p.maxEnergy);
            m.put("blocking", p.blocking);
            m.put("channeling", p.channeling);
            m.put("ack", p.lastSeq);
            entities.add(m);
        }
        for (EnemyEntity e : enemies) {
            Map<String, Object> m = baseEntity(e);
            m.put("type", e.type.name());
            entities.add(m);
        }
        List<Map<String, Object>> shots = new ArrayList<>();
        for (Projectile pr : projectiles) {
            shots.add(Messages.map("id", pr.id, "skill", pr.skill.id(), "x", Messages.r3(pr.x),
                    "y", Messages.r3(pr.y), "vx", Messages.r3(pr.vx), "vy", Messages.r3(pr.vy)));
        }
        broadcast(Messages.of("t", "ZONE_SNAPSHOT", "tick", tick, "time", System.currentTimeMillis(),
                "zone", map.id(), "entities", entities, "projectiles", shots));
    }

    private Map<String, Object> baseEntity(Entity e) {
        return Messages.map("id", e.id, "kind", e.kind(), "name", e.name,
                "x", Messages.r3(e.x), "y", Messages.r3(e.y), "fx", Messages.r3(e.fx), "fy", Messages.r3(e.fy),
                "hp", e.hp, "maxHp", e.maxHp, "dead", e.dead);
    }

    private void broadcast(String json) {
        forEachPlayer(p -> send(p, json));
    }

    private void forEachPlayer(Consumer<PlayerEntity> action) {
        for (PlayerEntity p : players.values()) {
            action.accept(p);
        }
    }

    private void send(PlayerEntity p, String json) {
        try {
            if (p.connection.isOpen()) {
                p.connection.send(json);
            }
        } catch (RuntimeException e) {
            log.debug("Send failed for {}", p.id, e);
        }
    }
}
