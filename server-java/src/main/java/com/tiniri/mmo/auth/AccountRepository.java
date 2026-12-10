package com.tiniri.mmo.auth;

import java.util.Optional;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class AccountRepository {

    private final JdbcClient jdbc;

    public AccountRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Account> findByUsername(String username) {
        return jdbc.sql("SELECT id, username, password_hash FROM accounts WHERE lower(username) = lower(:u)")
                .param("u", username)
                .query((rs, n) -> new Account(rs.getLong("id"), rs.getString("username"),
                        rs.getString("password_hash")))
                .optional();
    }

    /** @throws DuplicateKeyException if the username is taken */
    public Account create(String username, String passwordHash) {
        long id = jdbc.sql("INSERT INTO accounts (username, password_hash) VALUES (:u, :h) RETURNING id")
                .param("u", username)
                .param("h", passwordHash)
                .query(Long.class)
                .single();
        return new Account(id, username, passwordHash);
    }

    public void touchLogin(long id) {
        jdbc.sql("UPDATE accounts SET last_login_at = now() WHERE id = :id").param("id", id).update();
    }
}
