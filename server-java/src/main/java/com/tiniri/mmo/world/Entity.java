package com.tiniri.mmo.world;

/** Mutable simulation state; only touched from the owning room's tick thread. */
public abstract class Entity {

    public static final double RADIUS = 0.35;

    public final String id;
    public final String name;
    public final double radius;
    public double x;
    public double y;
    public double fx = 1;
    public double fy = 0;
    public int hp;
    public int maxHp;
    public boolean dead;

    protected Entity(String id, String name, int maxHp, double radius) {
        this.id = id;
        this.name = name;
        this.maxHp = maxHp;
        this.hp = maxHp;
        this.radius = radius;
    }

    public abstract String kind();
}
