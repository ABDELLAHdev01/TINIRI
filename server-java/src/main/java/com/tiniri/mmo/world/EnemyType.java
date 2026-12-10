package com.tiniri.mmo.world;

public enum EnemyType {
    SAND_WRAITH("Sand Wraith", 60, 2.4, 9, 6.0, 25),
    DUNE_SCORPION("Dune Scorpion", 40, 3.0, 7, 5.0, 18),
    SANDSTONE_GOLEM("Sandstone Golem", 140, 1.6, 18, 4.5, 60);

    public final String displayName;
    public final int maxHp;
    /** Tiles per second. */
    public final double speed;
    public final int damage;
    public final double aggroRange;
    public final int xpReward;

    EnemyType(String displayName, int maxHp, double speed, int damage, double aggroRange, int xpReward) {
        this.displayName = displayName;
        this.maxHp = maxHp;
        this.speed = speed;
        this.damage = damage;
        this.aggroRange = aggroRange;
        this.xpReward = xpReward;
    }
}
