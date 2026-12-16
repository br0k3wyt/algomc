package net.algomc.banished.fabric;

import eu.pb4.polymer.core.api.item.SimplePolymerItem;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import net.algomc.banished.logic.PearlClock;
import net.algomc.banished.logic.Prisoner;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;

/** Server-side items (Polymer shows vanilla clients a vanilla look-alike). */
public final class BanishedItems {
    public static final String PEARL_KEY = "algomc_pearl";
    public static final String CLAIMED_KEY = "algomc_essence_claimed";
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'").withZone(ZoneOffset.UTC);

    public static Item PEARL;
    public static Item ESSENCE;
    public static Item BOTTLED_ESSENCE;

    private BanishedItems() {}

    /** The pearl: looks like an eye of ender with a glint, can't stack, does nothing when used. */
    public static final class PearlItem extends SimplePolymerItem {
        public PearlItem(Item.Properties p) {
            super(p, Items.ENDER_EYE);
        }

        @Override
        public void onDestroyed(ItemEntity entity) {
            // Burnt in fire or lava, pricked by cactus, blown up.
            BanishedMod.pearlDestroyed(entity.getItem());
        }
    }

    static void register() {
        PEARL = register("prison_pearl", PearlItem::new, new Item.Properties().stacksTo(1)
            .component(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true)
            .component(DataComponents.ITEM_NAME, Component.literal("Pearl")));
        ESSENCE = register("player_essence", p -> new SimplePolymerItem(p, Items.ECHO_SHARD), new Item.Properties()
            .component(DataComponents.ITEM_NAME, Component.literal("Player Essence")));
        BOTTLED_ESSENCE = register("bottled_essence", p -> new SimplePolymerItem(p, Items.DRAGON_BREATH), new Item.Properties()
            .component(DataComponents.ITEM_NAME, Component.literal("Bottled Essence"))
            .component(DataComponents.LORE, new ItemLore(List.of(gray("Never spoils. Can't be fed to a pearl.")))));
    }

    private static Item register(String id, Function<Item.Properties, Item> factory, Item.Properties props) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("algomc", id));
        return Registry.register(BuiltInRegistries.ITEM, key, factory.apply(props.setId(key)));
    }

    static Component gray(String s) {
        return Component.literal(s).withStyle(st -> st.withItalic(false).withColor(ChatFormatting.GRAY));
    }

    // ---------------------------------------------------------------- pearls

    public static ItemStack makePearl(Prisoner p, PearlClock.Settings s) {
        ItemStack stack = new ItemStack(PEARL);
        CompoundTag tag = new CompoundTag();
        tag.putString(PEARL_KEY, p.pearlId.toString());
        CustomData.set(DataComponents.CUSTOM_DATA, stack, tag);
        updatePearl(stack, p, s);
        return stack;
    }

    public static void updatePearl(ItemStack stack, Prisoner p, PearlClock.Settings s) {
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(p.name + "'s Pearl")
            .withStyle(st -> st.withItalic(false).withColor(ChatFormatting.LIGHT_PURPLE)));
        long left = PearlClock.millisLeft(p.essence, p.servedMillis, s);
        stack.set(DataComponents.LORE, new ItemLore(List.of(
            gray("Essence Remaining: " + PearlClock.formatDhm(left)),
            gray("Days Banished: " + (long) Math.floor(p.daysBanished())))));
    }

    /** The pearl id on a pearl stack, or null. */
    public static UUID pearlId(ItemStack stack) {
        if (stack.isEmpty() || !stack.is(PEARL)) return null;
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return null;
        return data.copyTag().getString(PEARL_KEY).map(BanishedItems::uuid).orElse(null);
    }

    private static UUID uuid(String s) {
        try {
            return UUID.fromString(s);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    // ---------------------------------------------------------------- essence

    public static ItemStack makeEssence(int count, long claimedAt, BanishedConfig c) {
        ItemStack stack = new ItemStack(ESSENCE, count);
        CompoundTag tag = new CompoundTag();
        tag.putLong(CLAIMED_KEY, claimedAt);
        CustomData.set(DataComponents.CUSTOM_DATA, stack, tag);
        long spoils = claimedAt + (long) (c.essenceSpoilDays * PearlClock.DAY);
        stack.set(DataComponents.LORE, new ItemLore(List.of(
            gray("Feed it to a pearl at an enchanting table."),
            gray("Spoils " + WHEN.format(Instant.ofEpochMilli(spoils))))));
        return stack;
    }

    public static boolean isEssence(ItemStack stack) {
        return !stack.isEmpty() && stack.is(ESSENCE);
    }

    public static boolean isSpoiled(ItemStack stack, long now, BanishedConfig c) {
        if (!isEssence(stack)) return false;
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        long claimed = data == null ? 0 : data.copyTag().getLongOr(CLAIMED_KEY, 0);
        return now >= claimed + (long) (c.essenceSpoilDays * PearlClock.DAY);
    }
}
