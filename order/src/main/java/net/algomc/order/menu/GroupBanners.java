package net.algomc.order.menu;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import net.algomc.core.AlgoCore;
import net.minecraft.world.item.ItemStack;

/** Saves banners as JSON so the plain-Java group data can hold them. */
public final class GroupBanners {
    private GroupBanners() {}

    public static String encode(ItemStack stack) {
        var ops = AlgoCore.server().registryAccess().createSerializationContext(JsonOps.INSTANCE);
        return ItemStack.CODEC.encodeStart(ops, stack.copyWithCount(1)).result().map(Object::toString).orElse(null);
    }

    public static ItemStack decode(String json) {
        if (json == null || AlgoCore.server() == null) return ItemStack.EMPTY;
        try {
            var ops = AlgoCore.server().registryAccess().createSerializationContext(JsonOps.INSTANCE);
            return ItemStack.CODEC.parse(ops, JsonParser.parseString(json)).result().orElse(ItemStack.EMPTY);
        } catch (RuntimeException e) {
            return ItemStack.EMPTY;
        }
    }
}
