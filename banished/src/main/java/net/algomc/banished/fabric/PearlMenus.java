package net.algomc.banished.fabric;

import eu.pb4.sgui.api.elements.GuiElementBuilder;
import eu.pb4.sgui.api.gui.SimpleGui;
import java.util.List;
import net.algomc.banished.logic.PearlClock;
import net.algomc.banished.logic.Prisoner;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;

/** Enchanting table: choose Enchanting or Pearl. The Pearl screen feeds essence into a pearl. */
public final class PearlMenus {
    private static final int PEARL_SLOT = 13;
    private static final int[] ESSENCE_SLOTS = {10, 11, 15, 16};
    private static final int BUTTON = 22;

    private PearlMenus() {}

    static void openChooser(ServerPlayer p, ServerLevel level, BlockPos pos, BlockState state) {
        SimpleGui gui = new SimpleGui(MenuType.GENERIC_9x1, p, false);
        gui.setTitle(Component.literal("Enchanting Table"));
        gui.setSlot(2, new GuiElementBuilder(Items.ENCHANTED_BOOK).setName(Component.literal("Enchanting").withStyle(ChatFormatting.AQUA))
            .setCallback(() -> {
                gui.close();
                p.level().getServer().execute(() -> p.openMenu(state.getMenuProvider(level, pos)));
            }));
        gui.setSlot(6, new GuiElementBuilder(Items.ENDER_EYE).glow().setName(Component.literal("Pearl").withStyle(ChatFormatting.LIGHT_PURPLE))
            .addLoreLine(BanishedItems.gray("Feed Player Essence to a pearl."))
            .setCallback(() -> {
                gui.close();
                p.level().getServer().execute(() -> openPearlScreen(p));
            }));
        for (int i : new int[] {0, 1, 3, 4, 5, 7, 8}) gui.setSlot(i, filler());
        gui.open();
    }

    private static GuiElementBuilder filler() {
        return new GuiElementBuilder(Items.STAINED_GLASS_PANE.gray()).hideTooltip();
    }

    static void openPearlScreen(ServerPlayer p) {
        SimpleContainer box = new SimpleContainer(5);
        SimpleGui gui = new SimpleGui(MenuType.GENERIC_9x3, p, false) {
            @Override
            public void onPlayerClose(boolean success) {
                for (int i = 0; i < box.getContainerSize(); i++) {
                    ItemStack s = box.removeItemNoUpdate(i);
                    if (!s.isEmpty() && !p.getInventory().add(s)) p.spawnAtLocation(p.level(), s);
                }
            }
        };
        gui.setTitle(Component.literal("Pearl"));
        for (int i = 0; i < 27; i++) gui.setSlot(i, filler());
        gui.setSlot(PEARL_SLOT, new Slot(box, 0, 0, 0, Slot.Section.CONTAINER) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return BanishedItems.pearlId(stack) != null;
            }
        });
        for (int k = 0; k < ESSENCE_SLOTS.length; k++) {
            gui.setSlot(ESSENCE_SLOTS[k], new Slot(box, 1 + k, 0, 0, Slot.Section.CONTAINER) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return BanishedItems.isEssence(stack);
                }
            });
        }
        gui.setSlot(12, new GuiElementBuilder(Items.STAINED_GLASS_PANE.purple()).hideTooltip());
        gui.setSlot(14, new GuiElementBuilder(Items.STAINED_GLASS_PANE.purple()).hideTooltip());
        gui.setSlot(BUTTON, new GuiElementBuilder(Items.EXPERIENCE_BOTTLE).setName(Component.literal("Feed the pearl").withStyle(ChatFormatting.GREEN))
            .setLore(List.of(BanishedItems.gray("Put the pearl in the middle and"), BanishedItems.gray("1 to 4 essence beside it.")))
            .setCallback(() -> feed(p, box)));
        gui.open();
    }

    public static void feed(ServerPlayer p, SimpleContainer box) {
        ItemStack pearl = box.getItem(0);
        Prisoner pr = BanishedMod.active(BanishedItems.pearlId(pearl));
        if (pr == null) {
            p.sendSystemMessage(net.algomc.core.util.Msg.error("Put a pearl in the middle slot."));
            return;
        }
        BanishedConfig c = BanishedMod.cfg();
        PearlClock.Settings s = c.clock();
        double cap = PearlClock.capEssence(pr.daysBanished(), pr.capReductionDays, s);
        long now = System.currentTimeMillis();
        int added = 0;
        boolean spoiled = false;
        for (int i = 1; i <= 4; i++) {
            ItemStack e = box.getItem(i);
            if (BanishedItems.isSpoiled(e, now, c)) {
                spoiled = true;
                continue;
            }
            while (BanishedItems.isEssence(e) && !e.isEmpty() && pr.essence + 1 <= cap + 1e-9) {
                e.shrink(1);
                pr.essence += 1;
                added++;
            }
        }
        box.setChanged();
        BanishedItems.updatePearl(pearl, pr, s);
        if (added > 0) {
            p.sendSystemMessage(net.algomc.core.util.Msg.ok("Fed " + added + " essence to " + pr.name + "'s pearl. "
                + PearlClock.formatDhm(PearlClock.millisLeft(pr.essence, pr.servedMillis, s)) + " left."));
            BanishedMod.save();
        } else if (spoiled) {
            p.sendSystemMessage(net.algomc.core.util.Msg.error("That essence has spoiled."));
        } else {
            p.sendSystemMessage(net.algomc.core.util.Msg.error("The pearl is full (" + BanishedCommands.fmt(cap) + " essence) or there's no essence to add."));
        }
    }
}
