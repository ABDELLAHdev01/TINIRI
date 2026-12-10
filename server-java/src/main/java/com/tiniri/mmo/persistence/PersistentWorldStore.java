package com.tiniri.mmo.persistence;

import java.time.Duration;

import com.tiniri.mmo.character.CharacterRepository;
import com.tiniri.mmo.world.PlayerEntity;
import com.tiniri.mmo.world.WorldStore;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/** Saves character state to PostgreSQL and tracks online presence in Redis. Failures never break gameplay. */
@Component
public class PersistentWorldStore implements WorldStore {

    private static final Logger log = LoggerFactory.getLogger(PersistentWorldStore.class);

    private final CharacterRepository characters;
    private final StringRedisTemplate redis;

    public PersistentWorldStore(CharacterRepository characters, StringRedisTemplate redis) {
        this.characters = characters;
        this.redis = redis;
    }

    @Override
    public void save(PlayerEntity p) {
        try {
            characters.saveState(p.characterId, p.zoneId, p.x, p.y, Math.max(1, p.hp), p.maxHp,
                    (int) p.energy, p.level, p.xp);
        } catch (RuntimeException e) {
            log.warn("Could not save character {}", p.characterId, e);
        }
    }

    @Override
    public void setPresence(PlayerEntity p, boolean online) {
        String key = "tiniri:online:" + p.characterId;
        try {
            if (online) {
                redis.opsForValue().set(key, p.zoneId, Duration.ofHours(12));
            } else {
                redis.delete(key);
            }
        } catch (RuntimeException e) {
            log.debug("Redis presence update failed for {}", key, e);
        }
    }
}
