using System.Collections.Generic;

namespace Tiniri;

public record SkillInfo(string Id, string Name, int Cost, double Cooldown);

/// <summary>Display data for the three mastery skills (mirrors server SkillDef).</summary>
public static class SkillTable
{
    public static IReadOnlyList<SkillInfo> ForMastery(string mastery) => mastery switch
    {
        "SAND" => new SkillInfo[] { new("SAND_LASH", "Sand Lash", 10, 0.8), new("DUST_NOVA", "Dust Nova", 25, 4), new("SAND_STEP", "Sand Step", 15, 3) },
        "EMBER" => new SkillInfo[] { new("EMBER_BOLT", "Ember Bolt", 12, 0.7), new("EMBER_BURST", "Ember Burst", 30, 5), new("FLARE_DASH", "Flare Dash", 18, 3.5) },
        "ATLAS_STONE" => new SkillInfo[] { new("STONE_HURL", "Stone Hurl", 14, 1.2), new("QUAKE", "Atlas Quake", 30, 5), new("STONE_SKIN", "Stone Skin", 25, 8) },
        "WIND" => new SkillInfo[] { new("WIND_BLADE", "Wind Blade", 8, 0.5), new("GALE", "Gale", 22, 4), new("ZEPHYR_DASH", "Zephyr Dash", 12, 2) },
        _ => new SkillInfo[] { new("SKILL_1", "Skill 1", 0, 1), new("SKILL_2", "Skill 2", 0, 1), new("SKILL_3", "Skill 3", 0, 1) },
    };

    public static bool IsNova(string skillId) => skillId is "DUST_NOVA" or "EMBER_BURST" or "QUAKE" or "GALE";

    public static bool IsDash(string skillId) => skillId is "SAND_STEP" or "FLARE_DASH" or "ZEPHYR_DASH";
}
