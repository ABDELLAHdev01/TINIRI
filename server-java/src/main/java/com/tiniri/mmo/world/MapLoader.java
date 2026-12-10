package com.tiniri.mmo.world;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Loads and validates shared/maps/*.json. */
public final class MapLoader {

    private final JsonMapper mapper = JsonMapper.builder().build();

    public Map<String, GameMap> loadAll(Path dir) {
        if (!Files.isDirectory(dir)) {
            throw new IllegalStateException("Maps directory not found: " + dir.toAbsolutePath());
        }
        Map<String, GameMap> maps = new LinkedHashMap<>();
        try (Stream<Path> files = Files.list(dir)) {
            files.filter(p -> p.getFileName().toString().endsWith(".json")).sorted().forEach(p -> {
                GameMap map = load(p);
                maps.put(map.id(), map);
            });
        } catch (IOException e) {
            throw new IllegalStateException("Cannot list maps in " + dir, e);
        }
        if (maps.isEmpty()) {
            throw new IllegalStateException("No maps found in " + dir.toAbsolutePath());
        }
        for (GameMap map : maps.values()) {
            for (Warp warp : map.warps()) {
                if (!maps.containsKey(warp.targetZone())) {
                    throw new IllegalStateException(
                            "Warp " + warp.id() + " in " + map.id() + " targets unknown zone " + warp.targetZone());
                }
            }
        }
        return maps;
    }

    public GameMap load(Path file) {
        try {
            return parse(mapper.readTree(Files.readString(file)));
        } catch (IOException e) {
            throw new IllegalStateException("Cannot read map " + file, e);
        }
    }

    public GameMap parse(JsonNode root) {
        String id = root.path("id").asString("");
        if (id.isBlank()) {
            throw new IllegalStateException("Map is missing 'id'");
        }
        int width = root.path("width").asInt(0);
        int height = root.path("height").asInt(0);
        JsonNode tiles = root.path("tiles");
        if (width <= 0 || height <= 0 || tiles.size() != height) {
            throw new IllegalStateException("Map " + id + ": 'tiles' must contain " + height + " rows");
        }

        Map<Character, Boolean> legend = new LinkedHashMap<>();
        for (Map.Entry<String, JsonNode> e : root.path("legend").properties()) {
            if (e.getKey().length() != 1) {
                throw new IllegalStateException("Map " + id + ": legend key must be one character: " + e.getKey());
            }
            legend.put(e.getKey().charAt(0), e.getValue().path("solid").asBoolean(false));
        }

        String[] rows = new String[height];
        boolean[][] solid = new boolean[height][width];
        for (int y = 0; y < height; y++) {
            String row = tiles.get(y).asString("");
            if (row.length() != width) {
                throw new IllegalStateException(
                        "Map " + id + ": row " + y + " has length " + row.length() + ", expected " + width);
            }
            rows[y] = row;
            for (int x = 0; x < width; x++) {
                Boolean isSolid = legend.get(row.charAt(x));
                if (isSolid == null) {
                    throw new IllegalStateException(
                            "Map " + id + ": tile '" + row.charAt(x) + "' at " + x + "," + y + " not in legend");
                }
                solid[y][x] = isSolid;
            }
        }

        List<Warp> warps = new ArrayList<>();
        for (JsonNode w : root.path("warps")) {
            warps.add(new Warp(w.path("id").asString(""), w.path("x").asDouble(), w.path("y").asDouble(),
                    w.path("w").asDouble(), w.path("h").asDouble(), w.path("targetZone").asString(""),
                    w.path("targetX").asDouble(), w.path("targetY").asDouble()));
        }
        List<EnemySpawn> spawns = new ArrayList<>();
        for (JsonNode s : root.path("enemySpawns")) {
            String type = s.path("type").asString("");
            EnemyType.valueOf(type);
            spawns.add(new EnemySpawn(type, s.path("x").asDouble(), s.path("y").asDouble(),
                    s.path("roamRadius").asDouble(3), Math.max(1, s.path("count").asInt(1))));
        }

        return new GameMap(id, root.path("name").asString(id),
                ZoneType.valueOf(root.path("zoneType").asString("SAFE")),
                width, height, root.path("tileSize").asInt(32), rows, solid,
                root.path("spawn").path("x").asDouble(1.5), root.path("spawn").path("y").asDouble(1.5),
                warps, spawns);
    }
}
