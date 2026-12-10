package com.tiniri.mmo.world;

/** Outbound channel to one client. Implementations must be thread-safe. */
public interface Connection {

    void send(String json);

    void close(String reason);

    boolean isOpen();
}
