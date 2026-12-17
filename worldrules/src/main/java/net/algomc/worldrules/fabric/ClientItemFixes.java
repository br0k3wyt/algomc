package net.algomc.worldrules.fabric;

import eu.pb4.polymer.core.api.item.PolymerItemUtils;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.TooltipDisplay;

/**
 * Vanilla clients only know vanilla defaults. Items whose rules changed on the server are sent with those
 * changes spelled out, so stack sizes, cooldowns and potion tooltips match what the server does.
 */
final class ClientItemFixes {
    private ClientItemFixes() {}

    static void init() {
        // Stack sizes and cooldowns the server changed: tell clients, so their inventory matches ours.
        PolymerItemUtils.syncDefaultComponent(Items.GOLDEN_APPLE, DataComponents.MAX_STACK_SIZE);
        PolymerItemUtils.syncDefaultComponent(Items.END_CRYSTAL, DataComponents.MAX_STACK_SIZE);
        PolymerItemUtils.syncDefaultComponent(Items.RESPAWN_ANCHOR, DataComponents.MAX_STACK_SIZE);
        PolymerItemUtils.syncDefaultComponent(Items.WIND_CHARGE, DataComponents.MAX_STACK_SIZE);
        PolymerItemUtils.syncDefaultComponent(Items.ELYTRA, DataComponents.MAX_DAMAGE);
        PolymerItemUtils.syncDefaultComponent(Items.FIRE_CHARGE, DataComponents.MAX_STACK_SIZE);
        PolymerItemUtils.syncDefaultComponent(Items.ENDER_PEARL, DataComponents.USE_COOLDOWN);
        // Potions with changed effects get their tooltip rewritten.
        PolymerItemUtils.CONTEXT_ITEM_CHECK.register((item, ctx) -> needsFix(item));
        PolymerItemUtils.ITEM_MODIFICATION_EVENT.register((original, client, ctx) -> {
            fix(original, client);
            return client;
        });
    }

    private static boolean needsFix(ItemInstance item) {
        PotionContents pc = item.get(DataComponents.POTION_CONTENTS);
        return pc != null && changedEffect(pc);
    }

    private static boolean changedEffect(PotionContents pc) {
        for (MobEffectInstance e : pc.getAllEffects()) {
            if (e.getEffect() == MobEffects.STRENGTH || e.getEffect() == MobEffects.WEAKNESS) return true;
        }
        return false;
    }

    private static void fix(ItemStack original, ItemStack client) {
        PotionContents pc = original.get(DataComponents.POTION_CONTENTS);
        if (pc != null && changedEffect(pc)) {
            List<Component> lines = new ArrayList<>();
            PotionContents.addPotionTooltip(pc.getAllEffects(), l -> lines.add(l.copy().withStyle(s -> s.withItalic(false))),
                original.getOrDefault(DataComponents.POTION_DURATION_SCALE, 1.0f), 20f);
            ItemLore old = original.get(DataComponents.LORE);
            if (old != null) lines.addAll(old.lines());
            client.set(DataComponents.LORE, new ItemLore(lines));
            TooltipDisplay td = original.getOrDefault(DataComponents.TOOLTIP_DISPLAY, TooltipDisplay.DEFAULT);
            client.set(DataComponents.TOOLTIP_DISPLAY, td.withHidden(DataComponents.POTION_CONTENTS, true));
        }
    }

    private static <T> void copy(ItemStack from, ItemStack to, net.minecraft.core.component.DataComponentType<T> type) {
        T v = from.get(type);
        if (v != null) to.set(type, v);
    }
}
