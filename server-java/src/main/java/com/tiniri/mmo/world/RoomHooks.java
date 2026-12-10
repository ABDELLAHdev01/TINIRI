package com.tiniri.mmo.world;

/** Callbacks from a room to the zone manager (all invoked on the room's tick thread). */
public interface RoomHooks {

    /** Player stepped on a warp; the room has already removed them. */
    default void transfer(PlayerEntity p, String targetZone, double x, double y) {
    }

    /** Dead player's respawn timer elapsed; the room has already removed them. */
    default void respawn(PlayerEntity p) {
    }

    default void joined(PlayerEntity p) {
    }

    /** Player removed because the connection ended. */
    default void left(PlayerEntity p) {
    }

    /** Progress worth persisting (level/xp changed). */
    default void progressed(PlayerEntity p) {
    }

    RoomHooks NOOP = new RoomHooks() {
    };
}
