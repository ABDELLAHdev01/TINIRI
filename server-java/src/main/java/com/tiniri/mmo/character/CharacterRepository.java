package com.tiniri.mmo.character;

import java.util.List;
import java.util.Optional;

import com.tiniri.mmo.world.SkillDef;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

@Repository
public class CharacterRepository {

    public static final int MAX_CHARACTERS_PER_ACCOUNT = 3;

    private static final String COLUMNS = "id, account_id, name, faction, mastery, level, xp, zone_id, "
            + "pos_x, pos_y, hp, max_hp, energy, max_energy";

    private static final RowMapper<CharacterRecord> MAPPER = (rs, n) -> new CharacterRecord(
            rs.getLong("id"), rs.getLong("account_id"), rs.getString("name"),
            Faction.valueOf(rs.getString("faction")), Mastery.valueOf(rs.getString("mastery")),
            rs.getInt("level"), rs.getLong("xp"), rs.getString("zone_id"),
            rs.getDouble("pos_x"), rs.getDouble("pos_y"), rs.getInt("hp"), rs.getInt("max_hp"),
            rs.getInt("energy"), rs.getInt("max_energy"));

    private final JdbcClient jdbc;

    public CharacterRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public List<CharacterRecord> findByAccount(long accountId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM characters WHERE account_id = :a ORDER BY id")
                .param("a", accountId).query(MAPPER).list();
    }

    public Optional<CharacterRecord> findByIdAndAccount(long id, long accountId) {
        return jdbc.sql("SELECT " + COLUMNS + " FROM characters WHERE id = :id AND account_id = :a")
                .param("id", id).param("a", accountId).query(MAPPER).optional();
    }

    public int countByAccount(long accountId) {
        return jdbc.sql("SELECT count(*) FROM characters WHERE account_id = :a")
                .param("a", accountId).query(Integer.class).single();
    }

    public List<String> skillIds(long characterId) {
        return jdbc.sql("SELECT skill_id FROM character_skills WHERE character_id = :c ORDER BY slot")
                .param("c", characterId).query(String.class).list();
    }

    /**
     * Creates a character with its three starter-mastery skills and starter inventory.
     *
     * @throws org.springframework.dao.DuplicateKeyException if the name is taken
     */
    @Transactional
    public CharacterRecord create(long accountId, String name, Faction faction, Mastery mastery) {
        long id = jdbc.sql("INSERT INTO characters (account_id, name, faction, mastery) "
                        + "VALUES (:a, :n, :f, :m) RETURNING id")
                .param("a", accountId).param("n", name)
                .param("f", faction.name()).param("m", mastery.name())
                .query(Long.class).single();

        SkillDef[] skills = SkillDef.forMastery(mastery);
        for (int i = 0; i < skills.length; i++) {
            jdbc.sql("INSERT INTO character_skills (character_id, slot, skill_id) VALUES (:c, :s, :k)")
                    .param("c", id).param("s", i + 1).param("k", skills[i].id()).update();
        }
        String[][] items = {{"TRAVELER_DJELLABA", "1"}, {"HARIRA_BREW", "3"}, {"MINT_TEA", "2"}};
        for (int i = 0; i < items.length; i++) {
            jdbc.sql("INSERT INTO inventory_items (character_id, item_key, quantity, slot) VALUES (:c, :k, :q, :s)")
                    .param("c", id).param("k", items[i][0]).param("q", Integer.parseInt(items[i][1]))
                    .param("s", i).update();
        }
        return findByIdAndAccount(id, accountId).orElseThrow();
    }

    public void saveState(long id, String zoneId, double x, double y, int hp, int maxHp, int energy,
                          int level, long xp) {
        jdbc.sql("UPDATE characters SET zone_id = :z, pos_x = :x, pos_y = :y, hp = :hp, max_hp = :mh, "
                        + "energy = :e, level = :l, xp = :xp, updated_at = now() WHERE id = :id")
                .param("z", zoneId).param("x", x).param("y", y).param("hp", hp).param("mh", maxHp)
                .param("e", energy).param("l", level).param("xp", xp).param("id", id).update();
    }
}
