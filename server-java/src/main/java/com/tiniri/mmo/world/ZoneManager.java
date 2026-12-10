package com.tiniri.mmo.world;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Owns every {@link ZoneRoom}, drives their 20 Hz loops and moves players between them. */
public final class ZoneManager {

    public static final String DEFAULT_ZONE = "medina_plaza";

    private static final Logger log = LoggerFactory.getLogger(ZoneManager.class);

    private final Map<String, GameMap> maps;
    private final Map<String, ZoneRoom> rooms = new ConcurrentHashMap<>();
    private final Map<Long, PlayerEntity> online = new ConcurrentHashMap<>();
    private final WorldStore store;
    private ScheduledExecutorService scheduler;
    private ExecutorService io;

    public ZoneManager(Map<String, GameMap> maps, WorldStore store) {
        if (!maps.containsKey(DEFAULT_ZONE)) {
            throw new IllegalStateException("Default zone '" + DEFAULT_ZONE + "' is missing");
        }
        this.maps = Map.copyOf(maps);
        this.store = store;
    }

    public void start() {
        RoomHooks hooks = new Hooks();
        long seed = System.nanoTime();
        for (GameMap map : maps.values()) {
            rooms.put(map.id(), new ZoneRoom(map, hooks, seed++));
        }
        scheduler = Executors.newScheduledThreadPool(rooms.size(), r -> {
            Thread t = new Thread(r, "zone-loop");
            t.setDaemon(true);
            return t;
        });
        io = Executors.newFixedThreadPool(2, r -> {
            Thread t = new Thread(r, "world-io");
            t.setDaemon(true);
            return t;
        });
        long periodNanos = TimeUnit.SECONDS.toNanos(1) / ZoneRoom.TICK_HZ;
        for (ZoneRoom room : rooms.values()) {
            scheduler.scheduleAtFixedRate(() -> safeTick(room), 0, periodNanos, TimeUnit.NANOSECONDS);
        }
        log.info("Started {} zone rooms at {} Hz: {}", rooms.size(), ZoneRoom.TICK_HZ, rooms.keySet());
    }

    public void stop() {
        if (scheduler != null) {
            scheduler.shutdownNow();
        }
        if (io != null) {
            io.shutdown();
        }
    }

    private void safeTick(ZoneRoom room) {
        try {
            room.tick();
        } catch (Throwable t) {
            log.error("Tick failed in zone {}", room.map().id(), t);
        }
    }

    public ZoneRoom room(String zoneId) {
        return rooms.get(zoneId);
    }

    public GameMap map(String zoneId) {
        return maps.get(zoneId);
    }

    /** Places an authenticated player into the world at their saved zone/position. */
    public void enter(PlayerEntity p) {
        PlayerEntity previous = online.put(p.characterId, p);
        if (previous != null && previous != p) {
            previous.connection.close("Logged in from another location");
        }
        GameMap map = maps.getOrDefault(p.zoneId, maps.get(DEFAULT_ZONE));
        double x = p.x;
        double y = p.y;
        boolean onWarp = false;
        for (Warp w : map.warps()) {
            onWarp |= w.contains(x, y);
        }
        if (onWarp || map.collides(x, y, p.radius)) {
            x = map.spawnX();
            y = map.spawnY();
        }
        rooms.get(map.id()).join(p, x, y);
    }

    /** Called when the connection ends. */
    public void leave(PlayerEntity p) {
        p.disconnected = true;
        online.remove(p.characterId, p);
        ZoneRoom room = rooms.get(p.zoneId);
        if (room != null) {
            room.leave(p);
        }
    }

    private void async(Runnable r) {
        try {
            io.execute(r);
        } catch (RuntimeException e) {
            log.debug("World IO rejected", e);
        }
    }

    private final class Hooks implements RoomHooks {

        @Override
        public void transfer(PlayerEntity p, String zone, double x, double y) {
            ZoneRoom target = rooms.getOrDefault(zone, rooms.get(DEFAULT_ZONE));
            async(() -> store.save(p));
            target.join(p, x, y);
        }

        @Override
        public void respawn(PlayerEntity p) {
            GameMap home = maps.get(DEFAULT_ZONE);
            p.zoneId = home.id();
            p.x = home.spawnX();
            p.y = home.spawnY();
            transfer(p, home.id(), home.spawnX(), home.spawnY());
        }

        @Override
        public void joined(PlayerEntity p) {
            async(() -> store.setPresence(p, true));
        }

        @Override
        public void left(PlayerEntity p) {
            async(() -> {
                store.save(p);
                store.setPresence(p, false);
            });
        }

        @Override
        public void progressed(PlayerEntity p) {
            async(() -> store.save(p));
        }
    }
}
