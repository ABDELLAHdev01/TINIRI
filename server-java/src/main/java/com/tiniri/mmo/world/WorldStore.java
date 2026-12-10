package com.tiniri.mmo.world;

/** Persistence/presence side effects, invoked off the game threads. */
public interface WorldStore {

    void save(PlayerEntity p);

    void setPresence(PlayerEntity p, boolean online);

    WorldStore NOOP = new WorldStore() {
        @Override
        public void save(PlayerEntity p) {
        }

        @Override
        public void setPresence(PlayerEntity p, boolean online) {
        }
    };
}
