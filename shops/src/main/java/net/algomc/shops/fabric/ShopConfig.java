package net.algomc.shops.fabric;

public final class ShopConfig {
    public String currency = "minecraft:diamond";
    public String currencyBlock = "minecraft:diamond_block";
    /** Making a shop needs and uses up a sign from your inventory. Off: the sign is made for you (it never drops). */
    public boolean requireSign = false;
    /** Most items or diamonds per trade. */
    public int maxAmount = 1728;
}
