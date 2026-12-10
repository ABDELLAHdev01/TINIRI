package com.tiniri.mmo.world;

/** Rectangular warp trigger in tile units. */
public record Warp(String id, double x, double y, double w, double h,
                   String targetZone, double targetX, double targetY) {

    public boolean contains(double px, double py) {
        return px >= x && px < x + w && py >= y && py < y + h;
    }
}
