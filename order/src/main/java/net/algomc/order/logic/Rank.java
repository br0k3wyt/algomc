package net.algomc.order.logic;

/** Fixed ranks, lowest to highest. */
public enum Rank {
    MEMBER("Member"),
    MOD("Mod"),
    ADMIN("Admin"),
    OWNER("Owner");

    private final String display;

    Rank(String display) {
        this.display = display;
    }

    public String display() {
        return display;
    }

    public boolean atLeast(Rank other) {
        return ordinal() >= other.ordinal();
    }

    public Rank above() {
        return this == OWNER ? OWNER : values()[ordinal() + 1];
    }

    public Rank below() {
        return this == MEMBER ? MEMBER : values()[ordinal() - 1];
    }

    public static Rank parse(String s) {
        for (Rank r : values()) {
            if (r.name().equalsIgnoreCase(s) || r.display.equalsIgnoreCase(s)) {
                return r;
            }
        }
        return null;
    }
}
