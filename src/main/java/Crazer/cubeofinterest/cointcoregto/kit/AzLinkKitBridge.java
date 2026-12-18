package Crazer.cubeofinterest.cointcoregto.kit;

import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.tree.LiteralCommandNode;
import dev.ftb.mods.ftbessentials.kit.Kit;
import dev.ftb.mods.ftbessentials.kit.KitManager;
import dev.ftb.mods.ftbessentials.util.BlockUtil;
import dev.ftb.mods.ftbessentials.util.InventoryUtil;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.slf4j.LoggerFactory;
import java.util.*;

@Mod.EventBusSubscriber(modid = "cointcoregto")
public final class AzLinkKitBridge {
    private static KitPurchaseLedger ledger;
    private static MinecraftServer owner;
    private AzLinkKitBridge() {}

    private static KitPurchaseLedger ledger(MinecraftServer server) {
        if (!server.isSameThread()) throw new UnsupportedOperationException("Kit credits require the server thread");
        if (owner != server) { ledger = new KitPurchaseLedger(server.getWorldPath(LevelResource.ROOT).resolve("cointcore/kit-purchases.json")); owner = server; }
        return ledger;
    }
    @SubscribeEvent public static void stopped(ServerStoppedEvent event) { ledger = null; owner = null; }

    /** Synchronous, durable API used by AzLink; operation UUID is the idempotency receipt. */
    public static int credit(UUID player, String key, int quantity, String receipt) {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || !server.isRunning()) throw new UnsupportedOperationException("Server not ready");
        Kit kit = resolve(key);
        return ledger(server).credit(player, kit.getKitName().trim().toLowerCase(Locale.ROOT), quantity, receipt);
    }
    public static Kit resolve(String key) {
        Kit match = null;
        for (Kit candidate : KitManager.getInstance().allKits()) {
            if (!candidate.getKitName().trim().toLowerCase(Locale.ROOT).equals(key)) continue;
            if (match != null) throw new IllegalArgumentException("Ambiguous kit key: " + key);
            match = candidate;
        }
        if (match == null) throw new UnsupportedOperationException("Kit not found: " + key);
        return match;
    }

    /** Extend FTB's admin root while retaining its original predicate on every administrative child. */
    public static LiteralArgumentBuilder<CommandSourceStack> commands(LiteralArgumentBuilder<CommandSourceStack> original) {
        LiteralCommandNode<CommandSourceStack> admin = original.build();
        var root = Commands.literal(admin.getLiteral()).requires(s -> s.getEntity() instanceof ServerPlayer || admin.canUse(s));
        if (admin.getCommand() != null) root.executes(c -> {
            if (admin.canUse(c.getSource())) return admin.getCommand().run(c);
            return balance(c.getSource());
        });
        else root.executes(c -> balance(c.getSource()));
        for (var child : admin.getChildren()) {
            var builder = child.createBuilder().requires(s -> admin.canUse(s) && child.canUse(s));
            for (var grandchild : child.getChildren()) builder.then(grandchild);
            root.then(builder);
        }
        root.then(Commands.literal("update_from_block_inv")
            .requires(source -> source.getEntity() instanceof ServerPlayer && admin.canUse(source))
            .then(Commands.argument("name", StringArgumentType.word())
                .suggests((context, builder) -> SharedSuggestionProvider.suggest(
                    KitManager.getInstance().allKits().stream().map(Kit::getKitName), builder))
                .executes(context -> updateFromBlock(
                    context.getSource(), StringArgumentType.getString(context, "name")))));
        root.then(Commands.literal("balance").executes(c -> balance(c.getSource())));
        root.then(Commands.argument("purchasedKit", StringArgumentType.word())
            .suggests((c, b) -> {
                ServerPlayer p = c.getSource().getPlayerOrException();
                ledger(c.getSource().getServer()).balances(p.getUUID()).keySet().stream()
                    .filter(n -> n.startsWith(b.getRemainingLowerCase())).forEach(b::suggest);
                return b.buildFuture();
            }).executes(c -> claim(c.getSource(), StringArgumentType.getString(c, "purchasedKit"))));
        return root;
    }

    private static int updateFromBlock(CommandSourceStack source, String name) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        KitManager manager = KitManager.getInstance();
        Kit existing = manager.get(name).orElse(null);
        if (existing == null) {
            source.sendFailure(Component.literal("Набор не найден: " + name));
            return 0;
        }

        var hit = BlockUtil.getFocusedBlock(player, 5.5D).orElse(null);
        if (hit == null || player.level().getBlockEntity(hit.getBlockPos()) == null) {
            source.sendFailure(Component.literal("Наведи прицел на сундук или другой контейнер."));
            return 0;
        }

        var items = InventoryUtil.getItemsInInventory(player.level(), hit.getBlockPos(), hit.getDirection());
        if (items.isEmpty()) {
            source.sendFailure(Component.literal("В контейнере нет доступных предметов."));
            return 0;
        }

        // Keep the same kit name for cooldowns, paid claims and the AzLink manifest save hook.
        manager.addKit(Kit.deepCopy(existing.getKitName(), items, existing.getCooldown(), existing.isAutoGrant()), true);
        source.sendSuccess(() -> Component.literal("Набор обновлён: " + existing.getKitName()), true);
        return 1;
    }

    private static int balance(CommandSourceStack source) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        var balances = ledger(source.getServer()).balances(source.getPlayerOrException().getUUID());
        source.sendSuccess(() -> Component.literal(balances.isEmpty() ? "Нет купленных наборов." : "Купленные наборы: " + balances), false);
        return balances.size();
    }
    private static int claim(CommandSourceStack source, String name) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        try {
            Kit kit = resolve(name);
            List<ItemStack> items = kit.getItems().stream().filter(s -> !s.isEmpty()).map(ItemStack::copy).toList();
            if (items.isEmpty()) throw new IllegalArgumentException("Набор пуст");
            KitPurchaseLedger store = ledger(source.getServer());
            if (!store.consume(player.getUUID(), name)) { source.sendFailure(Component.literal("Нет купленных получений: " + name)); return 0; }
            deliver(player, items);
            source.sendSuccess(() -> Component.literal("Получен набор " + name + ". Осталось: " + store.balance(player.getUUID(), name)), false);
            return 1;
        } catch (IllegalArgumentException | UnsupportedOperationException error) { source.sendFailure(Component.literal(error.getMessage())); return 0; }
    }
    /** The caller must reserve the balance first and pass independent stack copies. */
    public static void deliver(ServerPlayer player, List<ItemStack> items) {
        for (ItemStack stack : items) {
            player.getInventory().add(stack);
            if (!stack.isEmpty()) {
                var dropped = player.drop(stack, false);
                if (dropped != null) { dropped.setNoPickUpDelay(); dropped.setTarget(player.getUUID()); }
            }
        }
        player.containerMenu.broadcastChanges();
        savePlayer(player);
    }

    public static void changed(String name, boolean removed) {
        try {
            Class.forName("com.azuriom.azlink.forge.kits.ForgeKitHooks").getMethod(removed ? "removed" : "saved", String.class).invoke(null, name);
        } catch (ClassNotFoundException absent) {
            // AzLink remains optional.
        } catch (ReflectiveOperationException error) { LoggerFactory.getLogger("cointcoregto").warn("[KitManifest] Publication hook failed for {}", name, error); }
    }

    private static void savePlayer(ServerPlayer player) {
        try {
            // This project does not generate a Mixin refmap. Resolve the exact MCP/SRG names here instead.
            java.lang.reflect.Method save;
            try { save = net.minecraft.server.players.PlayerList.class.getDeclaredMethod("save", ServerPlayer.class); }
            catch (NoSuchMethodException production) { save = net.minecraft.server.players.PlayerList.class.getDeclaredMethod("m_6765_", ServerPlayer.class); }
            save.setAccessible(true);
            save.invoke(player.getServer().getPlayerList(), player);
        } catch (ReflectiveOperationException error) { throw new IllegalStateException("Cannot save kit recipient", error); }
    }
}
