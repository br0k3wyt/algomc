package net.algomc.order.menu;

import eu.pb4.sgui.api.elements.GuiElementBuilder;
import eu.pb4.sgui.api.gui.AnvilInputGui;
import eu.pb4.sgui.api.gui.SimpleGui;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** Shared building blocks for chest-style menus. Reusable by other AlgoMC mods. */
public final class MenuUtil {
    private MenuUtil() {}

    public static SimpleGui chest(ServerPlayer player, int rows, String title) {
        MenuType<?> type = switch (rows) {
            case 1 -> MenuType.GENERIC_9x1;
            case 2 -> MenuType.GENERIC_9x2;
            case 3 -> MenuType.GENERIC_9x3;
            case 4 -> MenuType.GENERIC_9x4;
            case 5 -> MenuType.GENERIC_9x5;
            default -> MenuType.GENERIC_9x6;
        };
        SimpleGui gui = new SimpleGui(type, player, false);
        gui.setTitle(Component.literal(title));
        return gui;
    }

    public static GuiElementBuilder button(Item item, String name, ChatFormatting color) {
        return new GuiElementBuilder(item).setName(Component.literal(name).withStyle(color)).hideDefaultTooltip();
    }

    public static Component lore(String text) {
        return Component.literal(text).withStyle(ChatFormatting.GRAY);
    }

    public static void fillBottom(SimpleGui gui) {
        int start = gui.getSize() - 9;
        for (int i = start; i < gui.getSize(); i++) {
            gui.setSlot(i, new GuiElementBuilder(Items.STAINED_GLASS_PANE.gray()).hideTooltip());
        }
    }

    /** Opens an anvil text box. onDone gets the typed text when the player clicks the result item. */
    public static void textInput(ServerPlayer player, String title, String initial, Consumer<String> onDone, Runnable onCancel) {
        AnvilInputGui gui = new AnvilInputGui(player, false) {
            private boolean finished;

            @Override
            public void onPlayerClose(boolean success) {
                if (success && !finished && onCancel != null) {
                    player.level().getServer().execute(onCancel);
                }
            }

            @Override
            public void onInput(String input) {
                setSlot(2, confirm(input));
            }

            private GuiElementBuilder confirm(String input) {
                return new GuiElementBuilder(Items.DYE.lime())
                    .setName(Component.literal(input.isBlank() ? "Type above" : "Confirm: " + input).withStyle(ChatFormatting.GREEN))
                    .setCallback((index, type, action, g) -> {
                        String text = getInput().trim();
                        if (text.isEmpty()) return;
                        finished = true;
                        close();
                        onDone.accept(text);
                    });
            }

            {
                setTitle(Component.literal(title));
                setDefaultInputValue(initial);
                setSlot(2, confirm(initial));
            }
        };
        gui.open();
    }
}
