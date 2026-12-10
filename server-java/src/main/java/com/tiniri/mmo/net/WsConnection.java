package com.tiniri.mmo.net;

import java.time.Duration;

import com.tiniri.mmo.world.Connection;

import org.springframework.web.reactive.socket.WebSocketSession;

import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

/** {@link Connection} over a reactive WebSocket session with a bounded outbound queue. */
final class WsConnection implements Connection {

    private static final int MAX_QUEUED = 512;

    private final WebSocketSession session;
    private final Sinks.Many<String> outbound = Sinks.many().unicast()
            .onBackpressureBuffer(new java.util.concurrent.LinkedBlockingQueue<>(MAX_QUEUED));
    private volatile boolean open = true;

    volatile long characterId = -1;
    volatile com.tiniri.mmo.world.PlayerEntity player;
    volatile boolean authenticated;
    volatile boolean joined;

    WsConnection(WebSocketSession session) {
        this.session = session;
    }

    Flux<String> outbound() {
        return outbound.asFlux();
    }

    String id() {
        return session.getId();
    }

    @Override
    public void send(String json) {
        if (!open) {
            return;
        }
        synchronized (this) {
            Sinks.EmitResult r = outbound.tryEmitNext(json);
            if (r.isFailure()) {
                // Client cannot keep up (queue overflow) or the sink is terminated: drop the connection.
                close("Outbound queue overflow");
            }
        }
    }

    @Override
    public void close(String reason) {
        if (!open) {
            return;
        }
        open = false;
        synchronized (this) {
            outbound.tryEmitComplete();
        }
        session.close().timeout(Duration.ofSeconds(2)).onErrorComplete().subscribe();
    }

    @Override
    public boolean isOpen() {
        return open;
    }

    void markClosed() {
        open = false;
    }
}
