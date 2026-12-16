package net.algomc.shops.logic;

import java.util.UUID;

/** A chest shop. Plain Java; the item is stored as JSON by the Fabric side. */
public final class Shop {
    public String dimension;
    public int x, y, z;
    public int signX, signY, signZ;
    public UUID owner;
    public String ownerName;
    /** When set, the shop shows this group's name (in its colour) instead of the owner's. */
    public Integer groupId;
    /** true: the shop sells items for diamonds. false: it buys items for diamonds. */
    public boolean selling;
    public String itemJson;
    public int amount;
    public int price;
    /** Price is in diamond blocks instead of diamonds. */
    public boolean blocks;
    public long createdAt;
    public transient Boolean lastInStock;

    public static String key(String dim, int x, int y, int z) {
        return dim + "|" + x + "|" + y + "|" + z;
    }

    public String chestKey() {
        return key(dimension, x, y, z);
    }

    public String signKey() {
        return key(dimension, signX, signY, signZ);
    }

    /** "64 - 1 <>" style price line: <> is diamonds, [] is diamond blocks. */
    public String priceLine() {
        return amount + " - " + price + " " + (blocks ? "[]" : "<>");
    }
}
