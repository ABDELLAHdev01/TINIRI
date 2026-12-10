package com.tiniri.mmo.auth;

public record Account(long id, String username, String passwordHash) {
}
