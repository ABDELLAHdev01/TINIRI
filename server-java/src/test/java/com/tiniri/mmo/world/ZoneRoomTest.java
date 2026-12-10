package com.tiniri.mmo.world;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import com.tiniri.mmo.character.Faction;
import com.tiniri.mmo.character.Mastery;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import tools.jackson.databind.JsonNode;

class ZoneRoomTest {

    static final class FakeConnection implements Connection {
        final List<String> messages = new CopyOnWriteArrayList<>();

        @Override
        public void send(String json) {
            messages.add(json);
        }

        @Override
        public void close(String reason) {
        }

        @Override
        public boolean isOpen() {
            return true;
        }

        List<JsonNode> ofType(String type) {
            List<JsonNode> out = new ArrayList<>();
            for (String m : messages) {
                JsonNode n = Messages.mapper().readTree(m);
                if (type.equals(n.path("t").asString(""))) {
                    out.add(n);
                }
            }
            return out;
        }
    }

    static final class RecordingHooks implements RoomHooks {
        final List<String> transfers = new ArrayList<>();

        @Override
        public void transfer(PlayerEntity p, String targetZone, double x, double y) {
            transfers.add(p.id + "->" + targetZone);
        }
    }

    private Map<String, GameMap> maps;
    private RecordingHooks hooks;

    @BeforeEach
    void setUp() {
        maps = new MapLoader().loadAll(Path.of("..", "shared", "maps"));
        hooks = new RecordingHooks();
    }

    private ZoneRoom room(String zone) {
        return new ZoneRoom(maps.get(zone), hooks, 42);
    }

    private PlayerEntity join(ZoneRoom room, long id, double x, double y) {
        PlayerEntity p = new PlayerEntity(id, "Hero" + id, Faction.MARRAKECH, Mastery.SAND, room.map().id(),
                x, y, 1, 0, 100, 100, 100, new FakeConnection());
        room.join(p, x, y);
        room.tick();
        assertThat(room.player(p.id)).isSameAs(p);
        return p;
    }

    private long seq;

    private void walk(ZoneRoom room, PlayerEntity p, double dx, double dy, int ticks) {
        for (int i = 0; i < ticks; i++) {
            room.input(p.id, ++seq, dx, dy);
            room.tick();
        }
    }

    @Test
    void movementIsSpeedLimitedAndInputsAreNormalised() {
        ZoneRoom room = room("dunes_outskirts");
        PlayerEntity p = join(room, 1, 10, 5.5);
        walk(room, p, 100, 0, 20);
        assertThat(p.x - 10).isBetween(4.5, 4.61);
        assertThat(p.y).isEqualTo(5.5);

        walk(room, p, 1, 1, 10);
        double moved = Math.hypot(p.x - 14.6, p.y - 5.5);
        assertThat(moved).isBetween(2.2, 2.31);
    }

    @Test
    void wallsBlockMovement() {
        ZoneRoom room = room("dunes_outskirts");
        PlayerEntity p = join(room, 1, 2.5, 5.5);
        walk(room, p, -1, 0, 60);
        assertThat(p.x).isGreaterThanOrEqualTo(1.0 + Entity.RADIUS - 1e-9);
    }

    @Test
    void steppingOnWarpTransfersPlayer() {
        ZoneRoom room = room("medina_plaza");
        PlayerEntity p = join(room, 1, 29.0, 10.0);
        walk(room, p, 1, 0, 10);
        assertThat(hooks.transfers).containsExactly("p1->dunes_outskirts");
        assertThat(room.player(p.id)).isNull();
        assertThat(p.zoneId).isEqualTo("dunes_outskirts");
    }

    @Test
    void safeZoneRejectsCombat() {
        ZoneRoom room = room("medina_plaza");
        PlayerEntity a = join(room, 1, 10, 5);
        PlayerEntity b = join(room, 2, 11, 5);
        room.cast(a.id, "MELEE", true, 1, 0);
        room.cast(a.id, "SKILL_1", true, 1, 0);
        room.tick();
        assertThat(b.hp).isEqualTo(100);
        assertThat(((FakeConnection) a.connection).ofType("ERROR")).hasSize(2)
                .allSatisfy(e -> assertThat(e.path("code").asString("")).isEqualTo("SAFE_ZONE"));
        assertThat(room.projectiles()).isEmpty();
    }

    @Test
    void meleeHitsPlayersInPvpZone() {
        ZoneRoom room = room("dunes_outskirts");
        PlayerEntity a = join(room, 1, 10, 5.5);
        PlayerEntity b = join(room, 2, 11, 5.5);
        room.cast(a.id, "MELEE", true, 1, 0);
        room.tick();
        assertThat(b.hp).isEqualTo(100 - ZoneRoom.MELEE_DAMAGE);
        assertThat(((FakeConnection) b.connection).ofType("DAMAGE_EVENT")).hasSize(1);

        // Cooldown prevents an immediate second hit.
        room.cast(a.id, "MELEE", true, 1, 0);
        room.tick();
        assertThat(b.hp).isEqualTo(100 - ZoneRoom.MELEE_DAMAGE);
    }

    @Test
    void frontalBlockReducesDamageAndDrainsEnergy() {
        ZoneRoom room = room("dunes_outskirts");
        PlayerEntity a = join(room, 1, 10, 5.5);
        PlayerEntity b = join(room, 2, 11, 5.5);
        b.fx = -1;
        b.fy = 0;
        room.cast(b.id, "BLOCK", true, 0, 0);
        room.tick();
        double energyBefore = b.energy;
        room.cast(a.id, "MELEE", true, 1, 0);
        room.tick();
        assertThat(b.hp).isEqualTo(100 - 3);
        assertThat(b.energy).isLessThan(energyBefore);
        assertThat(((FakeConnection) a.connection).ofType("DAMAGE_EVENT").get(0).path("blocked").asBoolean())
                .isTrue();
    }

    @Test
    void projectilesTravelAndHit() {
        ZoneRoom room = room("dunes_outskirts");
        PlayerEntity a = join(room, 1, 8, 5.5);
        PlayerEntity b = join(room, 2, 12, 5.5);
        room.cast(a.id, "SKILL_1", true, 1, 0);
        room.tick();
        assertThat(((FakeConnection) b.connection).ofType("PROJECTILE_SPAWN")).hasSize(1);
        assertThat(room.projectiles()).hasSize(1);
        assertThat(a.energy).isLessThan(100);
        for (int i = 0; i < 15; i++) {
            room.tick();
        }
        assertThat(b.hp).isEqualTo(100 - 14);
        assertThat(room.projectiles()).isEmpty();
    }

    @Test
    void projectilesStopAtWalls() {
        ZoneRoom room = room("dunes_outskirts");
        PlayerEntity a = join(room, 1, 2.5, 5.5);
        room.cast(a.id, "SKILL_1", true, -1, 0);
        for (int i = 0; i < 10; i++) {
            room.tick();
        }
        assertThat(room.projectiles()).isEmpty();
    }

    @Test
    void channelingRestoresEnergyAndIsInterruptedByDamage() {
        ZoneRoom room = room("dunes_outskirts");
        PlayerEntity a = join(room, 1, 10, 5.5);
        PlayerEntity b = join(room, 2, 11, 5.5);
        b.energy = 20;
        room.cast(b.id, "CHANNEL", true, 0, 0);
        for (int i = 0; i < 20; i++) {
            room.tick();
        }
        assertThat(b.channeling).isTrue();
        assertThat(b.energy).isGreaterThan(40);

        room.cast(a.id, "MELEE", true, 1, 0);
        room.tick();
        assertThat(b.channeling).isFalse();
        assertThat(((FakeConnection) b.connection).ofType("CHANNEL_STATE")).hasSize(2);
    }

    @Test
    void movingCancelsChanneling() {
        ZoneRoom room = room("dunes_outskirts");
        PlayerEntity a = join(room, 1, 10, 5.5);
        a.energy = 10;
        room.cast(a.id, "CHANNEL", true, 0, 0);
        room.tick();
        assertThat(a.channeling).isTrue();
        walk(room, a, 1, 0, 2);
        assertThat(a.channeling).isFalse();
    }

    @Test
    void roamingEnemiesAttackNearbyPlayers() {
        ZoneRoom room = room("dunes_outskirts");
        assertThat(room.enemies()).hasSize(6);
        PlayerEntity a = join(room, 1, 20, 5.5);
        for (int i = 0; i < 120; i++) {
            room.tick();
        }
        assertThat(a.hp).isLessThan(100);
    }

    @Test
    void killingEnemyGrantsXpAndSchedulesRespawn() {
        ZoneRoom room = room("dunes_outskirts");
        PlayerEntity a = join(room, 1, 20, 5.5);
        EnemyEntity e = room.enemies().get(0);
        e.hp = 1;
        e.x = a.x + 0.8;
        e.y = a.y;
        room.cast(a.id, "MELEE", true, 1, 0);
        room.tick();
        assertThat(e.dead).isTrue();
        assertThat(a.xp + (a.level - 1) * 100L).isGreaterThan(0);
    }

    @Test
    void chatIsBroadcastAndRateLimited() {
        ZoneRoom room = room("medina_plaza");
        PlayerEntity a = join(room, 1, 10, 5);
        PlayerEntity b = join(room, 2, 12, 5);
        room.chat(a.id, "Salam\u0007 alaykum");
        room.chat(a.id, "spam");
        room.tick();
        List<JsonNode> chats = ((FakeConnection) b.connection).ofType("CHAT_MSG");
        assertThat(chats).hasSize(1);
        assertThat(chats.get(0).path("text").asString("")).isEqualTo("Salam  alaykum");
        assertThat(((FakeConnection) a.connection).ofType("ERROR")).hasSize(1);
    }

    @Test
    void snapshotsListEntitiesAndAckInputs() {
        ZoneRoom room = room("dunes_outskirts");
        PlayerEntity a = join(room, 1, 10, 5.5);
        room.input(a.id, 77, 1, 0);
        room.tick();
        List<JsonNode> snaps = ((FakeConnection) a.connection).ofType("ZONE_SNAPSHOT");
        JsonNode last = snaps.get(snaps.size() - 1);
        assertThat(last.path("entities").size()).isEqualTo(1 + 6);
        assertThat(last.path("entities").get(0).path("ack").asLong()).isEqualTo(77);
    }
}
