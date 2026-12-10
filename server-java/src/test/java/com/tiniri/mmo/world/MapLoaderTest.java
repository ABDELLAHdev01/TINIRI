package com.tiniri.mmo.world;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Path;
import java.util.Map;

import org.junit.jupiter.api.Test;

class MapLoaderTest {

    private final Map<String, GameMap> maps = new MapLoader().loadAll(Path.of("..", "shared", "maps"));

    @Test
    void medinaIsSafeWithEastWarpToDunes() {
        GameMap medina = maps.get("medina_plaza");
        assertThat(medina.zoneType()).isEqualTo(ZoneType.SAFE);
        assertThat(medina.warps()).singleElement().satisfies(w -> {
            assertThat(w.targetZone()).isEqualTo("dunes_outskirts");
            assertThat(w.x()).isGreaterThan(medina.width() / 2.0);
        });
        assertThat(medina.enemySpawns()).isEmpty();
    }

    @Test
    void dunesArePvpWithWestWarpAndEnemies() {
        GameMap dunes = maps.get("dunes_outskirts");
        assertThat(dunes.zoneType()).isEqualTo(ZoneType.PVP);
        assertThat(dunes.warps()).singleElement().satisfies(w -> {
            assertThat(w.targetZone()).isEqualTo("medina_plaza");
            assertThat(w.x()).isLessThan(dunes.width() / 2.0);
        });
        assertThat(dunes.enemySpawns()).isNotEmpty();
    }

    @Test
    void warpDestinationsAreWalkableAndDoNotRetrigger() {
        for (GameMap map : maps.values()) {
            assertThat(map.collides(map.spawnX(), map.spawnY(), Entity.RADIUS)).as(map.id() + " spawn").isFalse();
            for (Warp warp : map.warps()) {
                GameMap target = maps.get(warp.targetZone());
                assertThat(target.collides(warp.targetX(), warp.targetY(), Entity.RADIUS))
                        .as(warp.id() + " destination").isFalse();
                assertThat(target.warps().stream().anyMatch(w -> w.contains(warp.targetX(), warp.targetY())))
                        .as(warp.id() + " must not land on a warp").isFalse();
            }
        }
    }

    @Test
    void enemySpawnPointsAreWalkable() {
        for (GameMap map : maps.values()) {
            for (EnemySpawn s : map.enemySpawns()) {
                assertThat(map.collides(s.x(), s.y(), 0.4)).as(map.id() + " " + s.type()).isFalse();
            }
        }
    }
}
