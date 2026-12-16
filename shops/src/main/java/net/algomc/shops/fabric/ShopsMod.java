package net.algomc.shops.fabric;

import com.google.gson.JsonParser;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.arguments.IntegerArgument;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.serialization.JsonOps;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.algomc.core.AlgoCore;
import net.algomc.core.config.ConfigHandle;
import net.algomc.core.config.ConfigManager;
import net.algomc.core.data.JsonFiles;
import net.algomc.core.util.Msg;
import net.algomc.order.fabric.Order;
import net.algomc.reinforcement.fabric.ReinforcementEvents;
import net.algomc.reinforcement.fabric.ReinforcementPermissions;
import net.algomc.reinforcement.fabric.Reinforcements;
import net.algomc.reinforcement.logic.Reinforcement;
import net.algomc.shops.logic.Shop;
import net.algomc.shops.logic.Slots;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.AttackBlockCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.WallSignBlock;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.state.BlockState;

/** Chest shops: /chestshop on, then left-click a reinforced chest with the item in hand. */
public final class ShopsMod implements ModInitializer {
    public static ConfigHandle<ShopConfig> CONFIG;
    private static final Map<String, Shop> BY_CHEST = new HashMap<>();
    private static final Map<String, Shop> BY_SIGN = new HashMap<>();
    private static final Map<UUID, Shop> PENDING = new HashMap<>();
    private static boolean dirty;
    private static int ticks;

    private static Path file() {
        return AlgoCore.dataDir().resolve("shops.json");
    }

    static ShopConfig cfg() {
        return CONFIG.get();
    }

    static String dim(Level level) {
        return level.dimension().identifier().toString();
    }

    @Override
    public void onInitialize() {
        CONFIG = ConfigManager.register("shops", ShopConfig.class, ShopConfig::new);
        ServerLifecycleEvents.SERVER_STARTED.register(s -> {
            BY_CHEST.clear();
            BY_SIGN.clear();
            for (Shop shop : JsonFiles.read(file(), Shop[].class, new Shop[0])) index(shop);
            dirty = false;
        });
        AlgoCore.registerSaver(() -> {
            if (dirty && AlgoCore.server() != null) {
                JsonFiles.write(file(), BY_CHEST.values().toArray(new Shop[0]));
                dirty = false;
            }
        });

        AttackBlockCallback.EVENT.register((player, level, hand, pos, dir) -> {
            if (!(player instanceof ServerPlayer p) || !(level instanceof ServerLevel sl) || hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
            Shop atSign = BY_SIGN.get(Shop.key(dim(sl), pos.getX(), pos.getY(), pos.getZ()));
            if (atSign != null && p.isShiftKeyDown()) {
                preview(p, sl, atSign);
                return InteractionResult.FAIL;
            }
            Shop pending = PENDING.get(p.getUUID());
            if (pending != null && sl.getBlockState(pos).getBlock() instanceof ChestBlock) {
                create(p, sl, pos, pending);
                return InteractionResult.FAIL;
            }
            return InteractionResult.PASS;
        });
        UseBlockCallback.EVENT.register((player, level, hand, hit) -> {
            if (!(player instanceof ServerPlayer p) || !(level instanceof ServerLevel sl)) return InteractionResult.PASS;
            BlockPos pos = hit.getBlockPos();
            Shop shop = BY_SIGN.get(Shop.key(dim(sl), pos.getX(), pos.getY(), pos.getZ()));
            if (shop == null) return InteractionResult.PASS;
            if (hand == InteractionHand.MAIN_HAND) trade(p, sl, shop);
            return InteractionResult.SUCCESS;
        });
        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, be) -> {
            if (!(level instanceof ServerLevel sl)) return true;
            Shop shop = BY_SIGN.get(Shop.key(dim(sl), pos.getX(), pos.getY(), pos.getZ()));
            if (shop == null) return true;
            // The sign shares the chest's reinforcement: breaking it is a hit on the chest's reinforcement.
            if (!(player instanceof ServerPlayer p)) return false;
            BlockPos chestPos = new BlockPos(shop.x, shop.y, shop.z);
            if (p.isCreative()) {
                say(p, Msg.info("Shop signs can't be broken. Look at the shop and use /chestshop remove to close it."));
                sl.getServer().execute(() -> writeSign(sl, shop, true));
                return false;
            }
            if (Reinforcements.get(sl, chestPos) == null) {
                remove(shop);
                sl.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                return false;
            }
            net.algomc.reinforcement.fabric.ReinforcementLogic.onBreak(p, sl, chestPos, sl.getBlockState(chestPos));
            sl.getServer().execute(() -> { if (BY_SIGN.containsKey(shop.signKey())) writeSign(sl, shop, true); });
            return false;
        });
        ReinforcementEvents.REMOVED.register((level, pos, r) -> {
            Shop shop = BY_CHEST.get(Shop.key(dim(level), pos.getX(), pos.getY(), pos.getZ()));
            if (shop != null) {
                remove(shop);
                BlockPos sign = new BlockPos(shop.signX, shop.signY, shop.signZ);
                if (level.getBlockState(sign).getBlock() instanceof WallSignBlock) level.setBlockAndUpdate(sign, Blocks.AIR.defaultBlockState());
            }
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (++ticks % 100 == 0) refreshAll(server);
        });
        CommandRegistrationCallback.EVENT.register((d, r, e) -> registerCommands(d));
    }

    private static void index(Shop s) {
        BY_CHEST.put(s.chestKey(), s);
        BY_SIGN.put(s.signKey(), s);
    }

    private static void remove(Shop s) {
        BY_CHEST.remove(s.chestKey());
        BY_SIGN.remove(s.signKey());
        dirty = true;
    }

    // ---------------------------------------------------------------- commands

    private static void registerCommands(CommandDispatcher<CommandSourceStack> d) {
        d.register(Commands.literal("chestshop")
            .executes(c -> {
                c.getSource().sendSuccess(() -> tag(Msg.highlight("/chestshop on <sell|buy> <amount> <price> [d|db]")), false);
                c.getSource().sendSuccess(() -> tag(Msg.info("Then hold the item and left-click your reinforced chest. A sign appears on its front. d = diamonds, db = diamond blocks.")), false);
                c.getSource().sendSuccess(() -> tag(Msg.info("Example: /chestshop on sell 64 1 d sells 64 of the held item for 1 diamond. Looking at a shop: /chestshop group <group|me>, /chestshop remove.")), false);
                return 1;
            })
            .then(Commands.literal("off").executes(c -> {
                PENDING.remove(c.getSource().getPlayerOrException().getUUID());
                c.getSource().sendSuccess(() -> tag(Msg.ok("Setup off.")), false);
                return 1;
            }))
            .then(Commands.literal("on")
                .then(mode("sell", true))
                .then(mode("buy", false)))
            .then(Commands.literal("remove").executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                Shop s = lookedAt(p);
                if (s == null) { fail(p, "Look at a shop chest or its sign."); return 0; }
                Reinforcement r = Reinforcements.get(p.level(), new BlockPos(s.x, s.y, s.z));
                if (r != null && !Order.hasPermission(r.groupId, p.getUUID(), ReinforcementPermissions.CONTAINERS.id())) {
                    fail(p, "That isn't your shop.");
                    return 0;
                }
                end(p.level(), s);
                say(p, Msg.ok("Shop closed."));
                return 1;
            }))
            .then(Commands.literal("end").requires(Commands.hasPermission(net.minecraft.commands.CommandPermissionLevels.LEVEL_GAMEMASTERS)).executes(c -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                Shop s = lookedAt(p);
                if (s == null) { fail(p, "Look at a shop chest or its sign."); return 0; }
                end(p.level(), s);
                c.getSource().sendSuccess(() -> tag(Msg.ok("Ended " + ownerLabel(s) + "'s shop at " + s.x + " " + s.y + " " + s.z + ".")), true);
                return 1;
            }))
            .then(Commands.literal("group")
                .then(Commands.argument("group", net.minecraft.commands.arguments.StringArgument.word()).suggests(net.algomc.order.fabric.GroupCommands.MY_GROUPS)
                    .executes(c -> assignGroup(c.getSource().getPlayerOrException(), net.minecraft.commands.arguments.StringArgument.getString(c, "group"))))));
    }

    private static com.mojang.brigadier.builder.LiteralArgumentBuilder<CommandSourceStack> mode(String word, boolean selling) {
        var amount = Commands.argument("amount", IntegerArgument.integer(1, 1728));
        var price = Commands.argument("price", IntegerArgument.integer(1, 1728));
        price.executes(c -> setup(c, selling, false));
        for (String w : new String[] {"d", "diamond", "diamonds"}) price.then(Commands.literal(w).executes(c -> setup(c, selling, false)));
        for (String w : new String[] {"db", "block", "blocks"}) price.then(Commands.literal(w).executes(c -> setup(c, selling, true)));
        return Commands.literal(word).then(amount.then(price));
    }

    /** The shop whose chest or sign the player is looking at, within reach. */
    static Shop lookedAt(ServerPlayer p) {
        var hit = p.pick(6.0, 1.0f, false);
        if (!(hit instanceof net.minecraft.world.phys.BlockHitResult bh) || hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) return null;
        return shopAt(p.level(), bh.getBlockPos());
    }

    public static Shop shopAt(Level level, BlockPos pos) {
        String k = Shop.key(dim(level), pos.getX(), pos.getY(), pos.getZ());
        Shop s = BY_SIGN.get(k);
        if (s == null) s = BY_CHEST.get(k);
        if (s == null && level.getBlockState(pos).getBlock() instanceof ChestBlock) {
            BlockPos c = Reinforcements.canonical(level, pos, level.getBlockState(pos));
            s = BY_CHEST.get(Shop.key(dim(level), c.getX(), c.getY(), c.getZ()));
        }
        return s;
    }

    /** Closes a shop and takes its sign away. The chest and its contents stay. */
    public static void end(ServerLevel level, Shop s) {
        remove(s);
        BlockPos sign = new BlockPos(s.signX, s.signY, s.signZ);
        if (level.getBlockState(sign).getBlock() instanceof WallSignBlock) level.setBlockAndUpdate(sign, Blocks.AIR.defaultBlockState());
    }

    static String ownerLabel(Shop s) {
        net.algomc.order.logic.Group g = s.groupId == null ? null : Order.group(s.groupId);
        return g != null && !g.deleted ? Order.groups().displayName(g) : s.ownerName;
    }

    private static int assignGroup(ServerPlayer p, String name) {
        Shop s = lookedAt(p);
        if (s == null) { fail(p, "Look at a shop chest or its sign."); return 0; }
        Reinforcement r = Reinforcements.get(p.level(), new BlockPos(s.x, s.y, s.z));
        if (r == null || !Order.hasPermission(r.groupId, p.getUUID(), ReinforcementPermissions.CONTAINERS.id())) {
            fail(p, "That isn't your shop.");
            return 0;
        }
        if (name.equalsIgnoreCase("me") || name.equalsIgnoreCase("player")) {
            s.groupId = null;
            s.owner = p.getUUID();
            s.ownerName = p.getGameProfile().name();
        } else {
            net.algomc.order.logic.Group g = Order.groups().byName(name);
            if (g == null) { fail(p, "No group called " + name + "."); return 0; }
            if (!Order.groups().isMember(g.id, p.getUUID())) { fail(p, "You aren't in " + g.name + "."); return 0; }
            s.groupId = g.id;
        }
        dirty = true;
        writeSign(p.level(), s, true);
        say(p, Msg.ok("The shop now shows " + ownerLabel(s) + ". Change the colour with /group color " + (s.groupId == null ? "<group>" : ownerLabel(s)) + " <colour>."));
        return 1;
    }

    /** Same as /chestshop on ..., for the self-test. */
    public static void startSetup(UUID player, boolean selling, int amount, int price, boolean blocks) {
        Shop s = new Shop();
        s.selling = selling;
        s.amount = amount;
        s.price = price;
        s.blocks = blocks;
        PENDING.put(player, s);
    }

    public static boolean isShopSign(Level level, BlockPos pos) {
        return BY_SIGN.containsKey(Shop.key(dim(level), pos.getX(), pos.getY(), pos.getZ()));
    }

    private static int setup(CommandContext<CommandSourceStack> c, boolean selling, boolean blocks) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer p = c.getSource().getPlayerOrException();
        Shop s = new Shop();
        s.selling = selling;
        s.amount = Math.min(cfg().maxAmount, IntegerArgument.getInteger(c, "amount"));
        s.price = Math.min(cfg().maxAmount, IntegerArgument.getInteger(c, "price"));
        s.blocks = blocks;
        PENDING.put(p.getUUID(), s);
        say(p, Msg.ok("Setup on: " + (selling ? "selling " : "buying ") + s.amount + " for " + money(s.price, blocks)
            + ". Hold the item and left-click your reinforced chest. /chestshop off to cancel."));
        return 1;
    }

    // ---------------------------------------------------------------- creating

    private static void create(ServerPlayer p, ServerLevel level, BlockPos pos, Shop draft) {
        ItemStack held = p.getMainHandItem();
        if (held.isEmpty()) {
            say(p, Msg.error("Hold the item the shop should " + (draft.selling ? "sell" : "buy") + "."));
            return;
        }
        Reinforcement r = Reinforcements.get(level, pos);
        if (r == null) {
            say(p, Msg.error("Only reinforced chests can be shops."));
            return;
        }
        if (!Order.hasPermission(r.groupId, p.getUUID(), ReinforcementPermissions.CONTAINERS.id())) {
            say(p, Msg.error("You can't open that chest, so you can't make it a shop."));
            return;
        }
        Shop existing = BY_CHEST.get(Shop.key(dim(level), pos.getX(), pos.getY(), pos.getZ()));
        if (existing != null) {
            BlockPos oldSign = new BlockPos(existing.signX, existing.signY, existing.signZ);
            if (level.getBlockState(oldSign).getBlock() instanceof WallSignBlock) {
                say(p, Msg.error("That chest is already a shop. Look at it and /chestshop remove first to change it."));
                return;
            }
            remove(existing);
        }
        Direction facing = level.getBlockState(pos).getValue(ChestBlock.FACING);
        BlockPos signPos = pos.relative(facing);
        if (!level.getBlockState(signPos).canBeReplaced()) {
            say(p, Msg.error("The space in front of the chest must be empty for the sign."));
            return;
        }
        Block wallSign = Blocks.OAK_WALL_SIGN;
        int signSlot = -1;
        Inventory inv = p.getInventory();
        for (int i = 0; i < inv.getContainerSize() && signSlot < 0; i++) {
            ItemStack st = inv.getItem(i);
            if (st.is(ItemTags.SIGNS)) {
                Identifier id = BuiltInRegistries.ITEM.getKey(st.getItem());
                Block wb = BuiltInRegistries.BLOCK.getValue(Identifier.fromNamespaceAndPath(id.getNamespace(), id.getPath().replace("_sign", "_wall_sign")));
                if (wb instanceof WallSignBlock) {
                    wallSign = wb;
                    signSlot = i;
                }
            }
        }
        if (cfg().requireSign && !p.isCreative()) {
            if (signSlot < 0) {
                say(p, Msg.error("You need a sign in your inventory for the shop."));
                return;
            }
            inv.getItem(signSlot).shrink(1);
        }
        level.setBlockAndUpdate(signPos, wallSign.defaultBlockState().setValue(WallSignBlock.FACING, facing));

        Shop s = new Shop();
        s.dimension = dim(level);
        s.x = pos.getX();
        s.y = pos.getY();
        s.z = pos.getZ();
        s.signX = signPos.getX();
        s.signY = signPos.getY();
        s.signZ = signPos.getZ();
        s.owner = p.getUUID();
        s.ownerName = p.getGameProfile().name();
        s.selling = draft.selling;
        s.amount = draft.amount;
        s.price = draft.price;
        s.blocks = draft.blocks;
        s.itemJson = encode(level.getServer(), held.copyWithCount(1));
        s.createdAt = System.currentTimeMillis();
        index(s);
        dirty = true;
        PENDING.remove(p.getUUID());
        writeSign(level, s, true);
        say(p, Msg.ok("Shop made: " + (s.selling ? "selling " : "buying ") + s.amount + " " + held.getHoverName().getString()
            + " for " + money(s.price, s.blocks) + "."));
    }

    // ---------------------------------------------------------------- signs

    private static void writeSign(ServerLevel level, Shop s, boolean force) {
        BlockPos signPos = new BlockPos(s.signX, s.signY, s.signZ);
        if (!(level.getBlockEntity(signPos) instanceof SignBlockEntity sign)) return;
        ItemStack item = decode(level.getServer(), s.itemJson);
        Container chest = chest(level, s);
        boolean inStock = chest != null && (s.selling ? count(chest, matcher(item)) >= s.amount : count(chest, currency(s)) >= s.price);
        if (!force && s.lastInStock != null && s.lastInStock == inStock) return;
        s.lastInStock = inStock;
        String name = item.isEmpty() ? "?" : item.getHoverName().getString();
        if (name.length() > 15) name = name.substring(0, 15);
        net.algomc.order.logic.Group g = s.groupId == null ? null : Order.group(s.groupId);
        Component owner = g != null && !g.deleted ? Order.coloredName(g).withStyle(st -> Order.color(g) == null ? st.withColor(ChatFormatting.DARK_AQUA) : st)
            : Component.literal(s.ownerName);
        List<Component> lines = List.of(
            owner,
            Component.literal(name),
            Component.literal(s.priceLine()).withStyle(inStock ? ChatFormatting.DARK_GREEN : ChatFormatting.RED),
            Component.literal(s.selling ? "Selling" : "Buying"));
        SignText text = new SignText(lines, lines, DyeColor.BLACK, false);
        sign.setText(text, SignTextSlot.FRONT);
        sign.setText(text, SignTextSlot.BACK);
        sign.setWaxed(true);
        sign.setChanged();
        BlockState st = level.getBlockState(signPos);
        level.sendBlockUpdated(signPos, st, st, Block.UPDATE_ALL);
    }

    private static void refreshAll(MinecraftServer server) {
        for (Shop s : new ArrayList<>(BY_CHEST.values())) {
            ServerLevel level = levelOf(server, s.dimension);
            if (level == null || level.getChunkSource().getChunkNow(s.x >> 4, s.z >> 4) == null) continue;
            BlockPos sign = new BlockPos(s.signX, s.signY, s.signZ);
            BlockPos chestPos = new BlockPos(s.x, s.y, s.z);
            BlockState chestState = level.getBlockState(chestPos);
            if (!(chestState.getBlock() instanceof ChestBlock) || Reinforcements.get(level, chestPos) == null) {
                remove(s);
                if (level.getBlockState(sign).getBlock() instanceof WallSignBlock) level.setBlockAndUpdate(sign, Blocks.AIR.defaultBlockState());
                continue;
            }
            if (!(level.getBlockState(sign).getBlock() instanceof WallSignBlock)) {
                // Knocked off by an explosion or water: the chest is still protected, so the sign comes back.
                if (!level.getBlockState(sign).canBeReplaced()) { remove(s); continue; }
                level.setBlockAndUpdate(sign, Blocks.OAK_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, chestState.getValue(ChestBlock.FACING)));
                writeSign(level, s, true);
                continue;
            }
            writeSign(level, s, false);
        }
    }

    private static ServerLevel levelOf(MinecraftServer server, String dim) {
        for (ServerLevel l : server.getAllLevels()) {
            if (dim(l).equals(dim)) return l;
        }
        return null;
    }

    // ---------------------------------------------------------------- trading

    private static void preview(ServerPlayer p, ServerLevel level, Shop s) {
        ItemStack item = decode(level.getServer(), s.itemJson);
        if (item.isEmpty()) return;
        Component name = Component.literal("[" + item.getHoverName().getString() + "]").withStyle(st -> st.withColor(ChatFormatting.AQUA)
            .withHoverEvent(new HoverEvent.ShowItem(ItemStackTemplate.fromNonEmptyStack(item))));
        say(p, Component.literal(ownerLabel(s) + (s.selling ? " sells " : " buys ") + s.amount + " x ").withStyle(ChatFormatting.GRAY)
            .append(name)
            .append(Component.literal(" for " + money(s.price, s.blocks) + ". Hover the item to see exactly what it is.").withStyle(ChatFormatting.GRAY)));
    }

    private static void trade(ServerPlayer p, ServerLevel level, Shop s) {
        ItemStack item = decode(level.getServer(), s.itemJson);
        Container chest = chest(level, s);
        if (item.isEmpty() || chest == null) {
            say(p, Msg.error("This shop is broken."));
            return;
        }
        ItemStack money = new ItemStack(currencyItem(s));
        Inventory inv = p.getInventory();
        Container playerMain = new MainInventory(inv);
        Predicate<ItemStack> isItem = matcher(item);
        Predicate<ItemStack> isMoney = currency(s);
        if (s.selling) {
            if (count(chest, isItem) < s.amount) { fail(p, "This shop is out of stock."); writeSign(level, s, false); return; }
            if (count(playerMain, isMoney) < s.price) { fail(p, "You need " + money(s.price, s.blocks) + "."); return; }
            if (room(playerMain, item) < s.amount) { fail(p, "Your inventory is full."); return; }
            if (room(chest, money) < s.price) { fail(p, "The shop chest is full."); return; }
            take(playerMain, isMoney, s.price);
            put(chest, money, s.price);
            take(chest, isItem, s.amount);
            put(playerMain, item, s.amount);
            say(p, Msg.ok("Bought " + s.amount + " " + item.getHoverName().getString() + " for " + money(s.price, s.blocks) + "."));
        } else {
            if (count(chest, isMoney) < s.price) { fail(p, "This shop has run out of " + (s.blocks ? "diamond blocks." : "diamonds.")); writeSign(level, s, false); return; }
            if (count(playerMain, isItem) < s.amount) { fail(p, "You need " + s.amount + " " + item.getHoverName().getString() + " (exactly as shown)."); return; }
            if (room(playerMain, money) < s.price) { fail(p, "Your inventory is full."); return; }
            if (room(chest, item) < s.amount) { fail(p, "The shop chest is full."); return; }
            take(playerMain, isItem, s.amount);
            put(chest, item, s.amount);
            take(chest, isMoney, s.price);
            put(playerMain, money, s.price);
            say(p, Msg.ok("Sold " + s.amount + " " + item.getHoverName().getString() + " for " + money(s.price, s.blocks) + "."));
        }
        chest.setChanged();
        inv.setChanged();
        writeSign(level, s, false);
    }

    private static void fail(ServerPlayer p, String text) {
        say(p, Msg.error(text));
    }

    static net.minecraft.network.chat.MutableComponent tag(Component body) {
        return Component.literal("[Chestshop] ").withStyle(ChatFormatting.GOLD).append(body);
    }

    static void say(ServerPlayer p, Component body) {
        p.sendSystemMessage(tag(body));
    }

    /** "1 diamond", "3 diamonds", "1 diamond block", "2 diamond blocks". */
    static String money(int n, boolean blocks) {
        return n + (blocks ? (n == 1 ? " diamond block" : " diamond blocks") : (n == 1 ? " diamond" : " diamonds"));
    }

    private static Container chest(ServerLevel level, Shop s) {
        BlockPos pos = new BlockPos(s.x, s.y, s.z);
        BlockState st = level.getBlockState(pos);
        if (!(st.getBlock() instanceof ChestBlock cb)) return null;
        return ChestBlock.getContainer(cb, st, level, pos, true);
    }

    private static Item currencyItem(Shop s) {
        Identifier id = Identifier.tryParse(s.blocks ? cfg().currencyBlock : cfg().currency);
        Item item = id == null ? null : BuiltInRegistries.ITEM.getValue(id);
        return item == null || item == Items.AIR ? (s.blocks ? Items.DIAMOND_BLOCK : Items.DIAMOND) : item;
    }

    private static Predicate<ItemStack> currency(Shop s) {
        Item item = currencyItem(s);
        ItemStack plain = new ItemStack(item);
        return st -> ItemStack.isSameItemSameComponents(st, plain);
    }

    private static Predicate<ItemStack> matcher(ItemStack template) {
        return st -> ItemStack.isSameItemSameComponents(st, template);
    }

    static int count(Container c, Predicate<ItemStack> match) {
        return Slots.count(c.getContainerSize(), i -> view(c.getItem(i), match));
    }

    static int room(Container c, ItemStack proto) {
        Predicate<ItemStack> match = matcher(proto);
        return Slots.room(c.getContainerSize(), i -> view(c.getItem(i), match), Math.min(proto.getMaxStackSize(), c.getMaxStackSize()));
    }

    private static Slots.View view(ItemStack st, Predicate<ItemStack> match) {
        return new Slots.View(st.isEmpty(), !st.isEmpty() && match.test(st), st.getCount(), st.getMaxStackSize());
    }

    static void take(Container c, Predicate<ItemStack> match, int n) {
        for (int i = 0; i < c.getContainerSize() && n > 0; i++) {
            ItemStack st = c.getItem(i);
            if (st.isEmpty() || !match.test(st)) continue;
            int k = Math.min(n, st.getCount());
            st.shrink(k);
            if (st.isEmpty()) c.setItem(i, ItemStack.EMPTY);
            n -= k;
        }
    }

    static void put(Container c, ItemStack proto, int n) {
        int max = Math.min(proto.getMaxStackSize(), c.getMaxStackSize());
        for (int i = 0; i < c.getContainerSize() && n > 0; i++) {
            ItemStack st = c.getItem(i);
            if (!st.isEmpty() && ItemStack.isSameItemSameComponents(st, proto) && st.getCount() < max) {
                int k = Math.min(n, max - st.getCount());
                st.grow(k);
                n -= k;
            }
        }
        for (int i = 0; i < c.getContainerSize() && n > 0; i++) {
            if (c.getItem(i).isEmpty()) {
                int k = Math.min(n, max);
                c.setItem(i, proto.copyWithCount(k));
                n -= k;
            }
        }
    }

    // ---------------------------------------------------------------- item json

    private static String encode(MinecraftServer server, ItemStack stack) {
        return ItemStack.CODEC.encodeStart(server.registryAccess().createSerializationContext(JsonOps.INSTANCE), stack)
            .result().map(Object::toString).orElse("{}");
    }

    private static ItemStack decode(MinecraftServer server, String json) {
        try {
            return ItemStack.CODEC.parse(server.registryAccess().createSerializationContext(JsonOps.INSTANCE), JsonParser.parseString(json))
                .result().orElse(ItemStack.EMPTY);
        } catch (RuntimeException e) {
            return ItemStack.EMPTY;
        }
    }

    /** The 36 main slots of a player inventory, as a container (no armor or offhand). */
    private record MainInventory(Inventory inv) implements Container {
        public int getContainerSize() { return Inventory.INVENTORY_SIZE; }
        public boolean isEmpty() { return false; }
        public ItemStack getItem(int i) { return inv.getItem(i); }
        public ItemStack removeItem(int i, int n) { return inv.removeItem(i, n); }
        public ItemStack removeItemNoUpdate(int i) { return inv.removeItemNoUpdate(i); }
        public void setItem(int i, ItemStack s) { inv.setItem(i, s); }
        public void setChanged() { inv.setChanged(); }
        public boolean stillValid(net.minecraft.world.entity.player.Player p) { return true; }
        public void clearContent() {}
    }
}
