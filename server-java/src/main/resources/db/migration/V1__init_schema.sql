-- Tiniri initial schema

CREATE TABLE accounts (
    id            BIGSERIAL PRIMARY KEY,
    username      VARCHAR(24)  NOT NULL,
    password_hash VARCHAR(100) NOT NULL,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    last_login_at TIMESTAMPTZ
);
CREATE UNIQUE INDEX ux_accounts_username ON accounts (lower(username));

CREATE TABLE characters (
    id         BIGSERIAL PRIMARY KEY,
    account_id BIGINT       NOT NULL REFERENCES accounts (id) ON DELETE CASCADE,
    name       VARCHAR(16)  NOT NULL,
    faction    VARCHAR(16)  NOT NULL CHECK (faction IN ('MARRAKECH', 'FEZ', 'SIJILMASSA', 'TANGIER')),
    mastery    VARCHAR(16)  NOT NULL CHECK (mastery IN ('SAND', 'EMBER', 'ATLAS_STONE', 'WIND')),
    level      INT          NOT NULL DEFAULT 1,
    xp         BIGINT       NOT NULL DEFAULT 0,
    zone_id    VARCHAR(64)  NOT NULL DEFAULT 'medina_plaza',
    pos_x      DOUBLE PRECISION NOT NULL DEFAULT 4.5,
    pos_y      DOUBLE PRECISION NOT NULL DEFAULT 10.5,
    hp         INT          NOT NULL DEFAULT 100,
    max_hp     INT          NOT NULL DEFAULT 100,
    energy     INT          NOT NULL DEFAULT 100,
    max_energy INT          NOT NULL DEFAULT 100,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX ux_characters_name ON characters (lower(name));
CREATE INDEX ix_characters_account ON characters (account_id);

CREATE TABLE character_skills (
    character_id BIGINT      NOT NULL REFERENCES characters (id) ON DELETE CASCADE,
    slot         SMALLINT    NOT NULL CHECK (slot BETWEEN 1 AND 3),
    skill_id     VARCHAR(32) NOT NULL,
    level        INT         NOT NULL DEFAULT 1,
    PRIMARY KEY (character_id, slot)
);

CREATE TABLE inventory_items (
    id           BIGSERIAL PRIMARY KEY,
    character_id BIGINT      NOT NULL REFERENCES characters (id) ON DELETE CASCADE,
    item_key     VARCHAR(48) NOT NULL,
    quantity     INT         NOT NULL DEFAULT 1 CHECK (quantity > 0),
    slot         INT         NOT NULL,
    UNIQUE (character_id, slot)
);
CREATE INDEX ix_inventory_character ON inventory_items (character_id);
