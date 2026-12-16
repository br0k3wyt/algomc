package net.algomc.shops.fabric;

public final class ShopConfig {
    public String currency = "minecraft:diamond";
    public String currencyBlock = "minecraft:diamond_block";
    /** Making a shop uses up one sign from your inventory (the shop sign never drops). */
    public boolean consumeSign = true;
    /** Most items or diamonds per trade. */
    public int maxAmount = 1728;
}
