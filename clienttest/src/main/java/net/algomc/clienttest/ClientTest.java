package net.algomc.clienttest;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;

/** Scripted checks from a real client. Everything is logged with a CLIENTTEST prefix. */
public final class ClientTest implements ClientModInitializer {
    private int t = -1;
    private int applesBefore;
    private BlockPos target;

    private static void log(String s) {
        System.out.println("CLIENTTEST " + s);
    }

    @Override
    public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private int find(Inventory inv, Item item) {
        for (int i = 0; i < 9; i++) if (inv.getItem(i).is(item)) return i;
        return -1;
    }

    private int count(Inventory inv, Item item) {
        int n = 0;
        for (int i = 0; i < inv.getContainerSize(); i++) if (inv.getItem(i).is(item)) n += inv.getItem(i).getCount();
        return n;
    }

    private void cmd(Minecraft mc, String c) {
        mc.player.connection.sendCommand(c);
    }

    private void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.gameRenderer.mainRenderTarget(), 1, c -> log("screenshot " + name + ": " + c.getString()));
    }

    private void tick(Minecraft mc) {
        if (mc.player == null || mc.level == null) return;
        t++;
        var p = mc.player;
        var inv = p.getInventory();
        if (t == 80 && p.isDeadOrDying()) p.respawn();
        switch (t) {
            case 100 -> {
                for (String c : new String[] {"gamemode survival", "clear @s", "effect clear @s", "time set day", "weather clear",
                    "give @s golden_apple 20", "give @s potion[potion_contents={potion:\"minecraft:strength\"}]",
                    "give @s potion[potion_contents={potion:\"minecraft:weakness\"}]", "give @s ender_pearl 4",
                    "give @s stone 10", "give @s diamond_pickaxe", "effect give @s saturation 1 10 true"}) cmd(mc, c);
            }
            case 140 -> {
                for (int i = 0; i < inv.getContainerSize(); i++) {
                    ItemStack s = inv.getItem(i);
                    if (s.isEmpty()) continue;
                    log("slot " + i + " " + s.getItem() + " x" + s.getCount() + " max=" + s.getMaxStackSize()
                        + " cooldown=" + s.get(DataComponents.USE_COOLDOWN));
                    if (s.is(Items.POTION)) {
                        for (Component line : s.getTooltipLines(Item.TooltipContext.of(mc.level), p, TooltipFlag.NORMAL)) log("  tooltip: " + line.getString());
                    }
                }
            }
            case 160 -> {
                int slot = find(inv, Items.GOLDEN_APPLE);
                inv.setSelectedSlot(slot);
                applesBefore = count(inv, Items.GOLDEN_APPLE);
                log("eating golden apple from slot " + slot + ", have " + applesBefore + ", food=" + p.getFoodData().getFoodLevel());
            }
            case 162 -> {
                mc.options.keyUse.setDown(true);
                mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
            }
            case 230 -> mc.options.keyUse.setDown(false);
            case 250 -> log("golden apples after eating: " + count(inv, Items.GOLDEN_APPLE) + " (before " + applesBefore + "), absorption="
                + p.getAbsorptionAmount() + " using=" + p.isUsingItem());
            case 260 -> {
                inv.setSelectedSlot(find(inv, Items.ENDER_PEARL));
                p.setXRot(-60);
            }
            case 262 -> mc.gameMode.useItem(p, InteractionHand.MAIN_HAND);
            case 280 -> log("ender pearl cooldown percent after 1s: " + p.getCooldowns().getCooldownPercent(new ItemStack(Items.ENDER_PEARL), 0));
            case 300 -> {
                cmd(mc, "effect give @s slow_falling 30 0 true");
                cmd(mc, "tp @s ~ 200 ~ -90 0");
                cmd(mc, "group create Testers");
            }
            case 304 -> {
                cmd(mc, "execute at @s run fill ~-2 199 ~-3 ~6 199 ~3 glass");
                cmd(mc, "execute at @s run setblock ~2 201 ~ stone");
                cmd(mc, "execute at @s run setblock ~2 201 ~1 dirt");
            }
            case 330 -> {
                target = new BlockPos(p.getBlockX() + 2, 201, p.getBlockZ());
                inv.setSelectedSlot(find(inv, Items.STONE));
                mc.options.keyShift.setDown(true);
            }
            case 335 -> mc.gameMode.startDestroyBlock(target, Direction.WEST);
            case 345 -> {
                mc.options.keyShift.setDown(false);
                mc.gameMode.stopDestroyBlock();
                cmd(mc, "build bypass");
            }
            case 360 -> {
                inv.setSelectedSlot(find(inv, Items.DIAMOND_PICKAXE));
                mc.gameMode.startDestroyBlock(target, Direction.WEST);
            }
            default -> { }
        }
        if (t > 360 && t < 420 && target != null) mc.gameMode.continueDestroyBlock(target, Direction.WEST);
        if (t == 422) shot(mc, "after_hits");
        if (t == 440) {
            // Sneak-punch an unreinforced block with an empty hand.
            inv.setSelectedSlot(8);
            mc.options.keyShift.setDown(true);
            mc.gameMode.startDestroyBlock(target.south(), Direction.WEST);
        }
        if (t == 446) shot(mc, "not_reinforced");
        if (t == 450) {
            mc.options.keyShift.setDown(false);
            mc.gameMode.stopDestroyBlock();
            log("done");
        }
        if (t == 470) mc.stop();
    }
}
