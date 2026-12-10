package com.tiniri.mmo.world;

public final class Projectile {

    public final String id;
    public final Entity owner;
    public final SkillDef skill;
    public final double radius = 0.2;
    public double x;
    public double y;
    public final double vx;
    public final double vy;
    public double remaining;

    public Projectile(String id, Entity owner, SkillDef skill, double x, double y, double vx, double vy) {
        this.id = id;
        this.owner = owner;
        this.skill = skill;
        this.x = x;
        this.y = y;
        this.vx = vx;
        this.vy = vy;
        this.remaining = skill.range();
    }
}
