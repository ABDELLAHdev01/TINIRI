package com.tiniri.mmo.world;

import com.tiniri.mmo.character.Mastery;

/**
 * @param speed    projectile speed (tiles/s)
 * @param range    projectile travel range or dash distance (tiles)
 * @param radius   nova radius (tiles)
 * @param duration guard duration (seconds)
 */
public record SkillDef(String id, String name, SkillKind kind, int energyCost, double cooldownSec,
                       int damage, double speed, double range, double radius, double duration) {

    private static SkillDef projectile(String id, String name, int cost, double cd, int dmg, double speed, double range) {
        return new SkillDef(id, name, SkillKind.PROJECTILE, cost, cd, dmg, speed, range, 0, 0);
    }

    private static SkillDef nova(String id, String name, int cost, double cd, int dmg, double radius) {
        return new SkillDef(id, name, SkillKind.NOVA, cost, cd, dmg, 0, 0, radius, 0);
    }

    private static SkillDef dash(String id, String name, int cost, double cd, double range) {
        return new SkillDef(id, name, SkillKind.DASH, cost, cd, 0, 0, range, 0, 0);
    }

    private static SkillDef guard(String id, String name, int cost, double cd, double duration) {
        return new SkillDef(id, name, SkillKind.GUARD, cost, cd, 0, 0, 0, 0, duration);
    }

    /** The three skills (slots 1-3) granted by a starter mastery. */
    public static SkillDef[] forMastery(Mastery mastery) {
        return switch (mastery) {
            case SAND -> new SkillDef[] {
                    projectile("SAND_LASH", "Sand Lash", 10, 0.8, 14, 11, 9),
                    nova("DUST_NOVA", "Dust Nova", 25, 4, 20, 2.4),
                    dash("SAND_STEP", "Sand Step", 15, 3, 3.5)};
            case EMBER -> new SkillDef[] {
                    projectile("EMBER_BOLT", "Ember Bolt", 12, 0.7, 16, 12, 10),
                    nova("EMBER_BURST", "Ember Burst", 30, 5, 26, 2.2),
                    dash("FLARE_DASH", "Flare Dash", 18, 3.5, 3)};
            case ATLAS_STONE -> new SkillDef[] {
                    projectile("STONE_HURL", "Stone Hurl", 14, 1.2, 22, 8, 7),
                    nova("QUAKE", "Atlas Quake", 30, 5, 24, 2.8),
                    guard("STONE_SKIN", "Stone Skin", 25, 8, 3)};
            case WIND -> new SkillDef[] {
                    projectile("WIND_BLADE", "Wind Blade", 8, 0.5, 10, 15, 11),
                    nova("GALE", "Gale", 22, 4, 14, 2.6),
                    dash("ZEPHYR_DASH", "Zephyr Dash", 12, 2, 4.5)};
        };
    }
}
