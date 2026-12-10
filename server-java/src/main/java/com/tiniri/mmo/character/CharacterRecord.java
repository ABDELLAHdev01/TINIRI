package com.tiniri.mmo.character;

public record CharacterRecord(long id, long accountId, String name, Faction faction, Mastery mastery,
                              int level, long xp, String zoneId, double posX, double posY,
                              int hp, int maxHp, int energy, int maxEnergy) {
}
