package com.tiniri.mmo.world;

import java.util.HashMap;
import java.util.Map;

import com.tiniri.mmo.character.Faction;
import com.tiniri.mmo.character.Mastery;

public final class PlayerEntity extends Entity {

    public final long characterId;
    public final Faction faction;
    public final Mastery mastery;
    public final Connection connection;
    public final int maxEnergy;
    public volatile String zoneId;
    public volatile boolean disconnected;

    public int level;
    public long xp;
    public double energy;

    public double inputX;
    public double inputY;
    public long inputTick;
    public long lastSeq;

    public boolean blocking;
    public boolean channeling;
    public long guardUntilTick;
    public long respawnTick;
    public long meleeReadyTick;
    public long lastChatTick = -1000;
    public final Map<String, Long> skillReadyTick = new HashMap<>();

    public PlayerEntity(long characterId, String name, Faction faction, Mastery mastery, String zoneId,
                        double x, double y, int level, long xp, int hp, int maxHp, int maxEnergy,
                        Connection connection) {
        super("p" + characterId, name, maxHp, RADIUS);
        this.characterId = characterId;
        this.faction = faction;
        this.mastery = mastery;
        this.zoneId = zoneId;
        this.x = x;
        this.y = y;
        this.level = level;
        this.xp = xp;
        this.hp = Math.max(1, Math.min(hp, maxHp));
        this.maxEnergy = maxEnergy;
        this.energy = maxEnergy;
        this.connection = connection;
    }

    @Override
    public String kind() {
        return "PLAYER";
    }
}
