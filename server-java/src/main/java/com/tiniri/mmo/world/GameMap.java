package com.tiniri.mmo.world;

import java.util.List;

/** Immutable tile map shared with the client (see shared/maps). Coordinates are tile units. */
public final class GameMap {

    private final String id;
    private final String name;
    private final ZoneType zoneType;
    private final int width;
    private final int height;
    private final int tileSize;
    private final String[] rows;
    private final boolean[][] solid;
    private final double spawnX;
    private final double spawnY;
    private final List<Warp> warps;
    private final List<EnemySpawn> enemySpawns;

    public GameMap(String id, String name, ZoneType zoneType, int width, int height, int tileSize,
                   String[] rows, boolean[][] solid, double spawnX, double spawnY,
                   List<Warp> warps, List<EnemySpawn> enemySpawns) {
        this.id = id;
        this.name = name;
        this.zoneType = zoneType;
        this.width = width;
        this.height = height;
        this.tileSize = tileSize;
        this.rows = rows;
        this.solid = solid;
        this.spawnX = spawnX;
        this.spawnY = spawnY;
        this.warps = List.copyOf(warps);
        this.enemySpawns = List.copyOf(enemySpawns);
    }

    public String id() { return id; }
    public String name() { return name; }
    public ZoneType zoneType() { return zoneType; }
    public int width() { return width; }
    public int height() { return height; }
    public int tileSize() { return tileSize; }
    public double spawnX() { return spawnX; }
    public double spawnY() { return spawnY; }
    public List<Warp> warps() { return warps; }
    public List<EnemySpawn> enemySpawns() { return enemySpawns; }
    public String row(int ty) { return rows[ty]; }

    /** Out-of-bounds tiles count as solid. */
    public boolean isSolid(int tx, int ty) {
        if (tx < 0 || ty < 0 || tx >= width || ty >= height) {
            return true;
        }
        return solid[ty][tx];
    }

    /** Circle-vs-solid-tile test. */
    public boolean collides(double cx, double cy, double r) {
        int minX = (int) Math.floor(cx - r);
        int maxX = (int) Math.floor(cx + r);
        int minY = (int) Math.floor(cy - r);
        int maxY = (int) Math.floor(cy + r);
        for (int ty = minY; ty <= maxY; ty++) {
            for (int tx = minX; tx <= maxX; tx++) {
                if (!isSolid(tx, ty)) {
                    continue;
                }
                double nx = Math.max(tx, Math.min(cx, tx + 1.0));
                double ny = Math.max(ty, Math.min(cy, ty + 1.0));
                double dx = cx - nx;
                double dy = cy - ny;
                if (dx * dx + dy * dy < r * r) {
                    return true;
                }
            }
        }
        return false;
    }
}
