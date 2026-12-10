package com.tiniri.mmo.config;

import java.nio.file.Path;
import java.util.Map;

import com.tiniri.mmo.net.GameWebSocketHandler;
import com.tiniri.mmo.world.GameMap;
import com.tiniri.mmo.world.MapLoader;
import com.tiniri.mmo.world.WorldStore;
import com.tiniri.mmo.world.ZoneManager;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.HandlerMapping;
import org.springframework.web.reactive.handler.SimpleUrlHandlerMapping;
import org.springframework.web.reactive.socket.server.support.WebSocketHandlerAdapter;

@Configuration
public class WorldConfig {

    @Bean(initMethod = "start", destroyMethod = "stop")
    public ZoneManager zoneManager(TiniriProperties props, WorldStore store) {
        Map<String, GameMap> maps = new MapLoader().loadAll(Path.of(props.mapsDir()));
        return new ZoneManager(maps, store);
    }

    @Bean
    public HandlerMapping webSocketMapping(GameWebSocketHandler handler) {
        return new SimpleUrlHandlerMapping(Map.of("/ws", handler), -1);
    }

    @Bean
    public WebSocketHandlerAdapter webSocketHandlerAdapter() {
        return new WebSocketHandlerAdapter();
    }
}
