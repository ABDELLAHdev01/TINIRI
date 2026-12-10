package com.tiniri.mmo.character;

/** Moroccan city-state a character pledges to. */
public enum Faction {
    MARRAKECH("Marrakech, the Red City"),
    FEZ("Fez, the Scholar City"),
    SIJILMASSA("Sijilmassa, Gate of the Sahara"),
    TANGIER("Tangier, the Wind Harbor");

    private final String displayName;

    Faction(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }
}
