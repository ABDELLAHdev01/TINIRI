package com.tiniri.mmo.net;

import java.time.Duration;
import java.util.List;
import java.util.OptionalLong;

import com.tiniri.mmo.auth.TokenService;
import com.tiniri.mmo.character.CharacterRecord;
import com.tiniri.mmo.character.CharacterRepository;
import com.tiniri.mmo.world.Messages;
import com.tiniri.mmo.world.PlayerEntity;
import com.tiniri.mmo.world.SkillDef;
import com.tiniri.mmo.world.ZoneManager;
import com.tiniri.mmo.world.ZoneRoom;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.socket.WebSocketHandler;
import org.springframework.web.reactive.socket.WebSocketSession;

import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;
import tools.jackson.databind.JsonNode;

/** The {@code /ws} endpoint (Reactor Netty): authenticates, then forwards inputs to the player's {@link ZoneRoom}. */
@Component
public class GameWebSocketHandler implements WebSocketHandler {

    private static final Logger log = LoggerFactory.getLogger(GameWebSocketHandler.class);
    private static final Duration AUTH_TIMEOUT = Duration.ofSeconds(10);

    private final TokenService tokens;
    private final CharacterRepository characters;
    private final ZoneManager zones;

    public GameWebSocketHandler(TokenService tokens, CharacterRepository characters, ZoneManager zones) {
        this.tokens = tokens;
        this.characters = characters;
        this.zones = zones;
    }

    @Override
    public Mono<Void> handle(WebSocketSession session) {
        WsConnection conn = new WsConnection(session);

        Mono<Void> inbound = session.receive()
                .map(m -> m.getPayloadAsText())
                .concatMap(text -> handleMessage(conn, text))
                .then();
        Mono<Void> outbound = session.send(conn.outbound().map(session::textMessage));
        Mono<Void> authTimeout = Mono.delay(AUTH_TIMEOUT)
                .flatMap(t -> conn.authenticated ? Mono.<Void>never() : Mono.fromRunnable(() -> {
                    conn.send(Messages.error("AUTH_REQUIRED", "AUTH not received in time"));
                    conn.close("auth timeout");
                }));

        return Mono.firstWithSignal(inbound, outbound, authTimeout)
                .onErrorResume(e -> {
                    log.debug("WebSocket {} terminated: {}", conn.id(), e.toString());
                    return Mono.empty();
                })
                .doFinally(signal -> {
                    conn.markClosed();
                    PlayerEntity p = conn.player;
                    if (p != null && conn.joined) {
                        zones.leave(p);
                    }
                });
    }

    private Mono<Void> handleMessage(WsConnection conn, String text) {
        JsonNode msg;
        try {
            msg = Messages.mapper().readTree(text);
        } catch (RuntimeException e) {
            conn.send(Messages.error("BAD_MESSAGE", "Invalid JSON"));
            return Mono.empty();
        }
        String type = msg.path("t").asString("");

        if (!conn.authenticated) {
            if (!type.equals("AUTH")) {
                conn.send(Messages.error("AUTH_REQUIRED", "Send AUTH first"));
                return Mono.empty();
            }
            // Database access is blocking: keep it off the Netty event loop.
            return Mono.fromRunnable(() -> authenticate(conn, msg)).subscribeOn(Schedulers.boundedElastic()).then();
        }

        try {
            dispatch(conn, type, msg);
        } catch (RuntimeException e) {
            log.debug("Bad message from {}: {}", conn.id(), e.toString());
            conn.send(Messages.error("BAD_MESSAGE", "Malformed " + type));
        }
        return Mono.empty();
    }

    private void authenticate(WsConnection conn, JsonNode msg) {
        try {
            OptionalLong accountId = tokens.verify(msg.path("token").asString(""));
            long characterId = msg.path("characterId").asLong(-1);
            CharacterRecord c = accountId.isPresent()
                    ? characters.findByIdAndAccount(characterId, accountId.getAsLong()).orElse(null)
                    : null;
            if (c == null) {
                conn.send(Messages.error("AUTH_FAILED", "Invalid token or character"));
                conn.close("auth failed");
                return;
            }
            conn.characterId = c.id();
            conn.player = new PlayerEntity(c.id(), c.name(), c.faction(), c.mastery(), c.zoneId(), c.posX(),
                    c.posY(), c.level(), c.xp(), c.hp(), c.maxHp(), c.maxEnergy(), conn);
            conn.authenticated = true;
            List<String> skills = List.of(SkillDef.forMastery(c.mastery())).stream().map(SkillDef::id).toList();
            conn.send(Messages.of("t", "AUTH_OK", "characterId", c.id(), "name", c.name(),
                    "faction", c.faction().name(), "mastery", c.mastery().name(), "zone", c.zoneId(),
                    "skills", skills));
        } catch (RuntimeException e) {
            log.warn("Authentication error", e);
            conn.send(Messages.error("AUTH_FAILED", "Authentication failed"));
            conn.close("auth error");
        }
    }

    private void dispatch(WsConnection conn, String type, JsonNode msg) {
        PlayerEntity p = conn.player;
        switch (type) {
            case "JOIN_ZONE" -> {
                if (!conn.joined) {
                    conn.joined = true;
                    zones.enter(p);
                }
            }
            case "PING" -> conn.send(Messages.of("t", "PONG", "ts", msg.path("ts").asLong(0)));
            case "MOVE_INPUT", "CAST_SKILL", "CHAT_MSG" -> {
                if (!conn.joined) {
                    conn.send(Messages.error("NOT_IN_ZONE", "Send JOIN_ZONE first"));
                    return;
                }
                ZoneRoom room = zones.room(p.zoneId);
                if (room == null) {
                    return;
                }
                switch (type) {
                    case "MOVE_INPUT" -> room.input(p.id, msg.path("seq").asLong(0),
                            msg.path("dx").asDouble(0), msg.path("dy").asDouble(0));
                    case "CAST_SKILL" -> room.cast(p.id, msg.path("skill").asString(""),
                            msg.path("active").asBoolean(true), msg.path("dx").asDouble(0),
                            msg.path("dy").asDouble(0));
                    default -> room.chat(p.id, msg.path("text").asString(""));
                }
            }
            default -> conn.send(Messages.error("BAD_MESSAGE", "Unknown message type " + type));
        }
    }
}
