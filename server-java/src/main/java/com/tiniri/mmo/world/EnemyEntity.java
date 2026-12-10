package com.tiniri.mmo.world;

public final class EnemyEntity extends Entity {

    public final EnemyType type;
    public final double homeX;
    public final double homeY;
    public final double roamRadius;

    public double wanderX;
    public double wanderY;
    public long nextWanderTick;
    public long attackReadyTick;
    public long respawnTick;

    public EnemyEntity(String id, EnemyType type, double homeX, double homeY, double roamRadius) {
        super(id, type.displayName, type.maxHp, 0.4);
        this.type = type;
        this.homeX = homeX;
        this.homeY = homeY;
        this.roamRadius = roamRadius;
        this.x = homeX;
        this.y = homeY;
        this.wanderX = homeX;
        this.wanderY = homeY;
    }

    @Override
    public String kind() {
        return "ENEMY";
    }
}
