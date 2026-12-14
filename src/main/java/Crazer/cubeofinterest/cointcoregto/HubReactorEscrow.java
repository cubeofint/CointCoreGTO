package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.level.storage.PlayerDataStorage;
import net.minecraftforge.fml.util.ObfuscationReflectionHelper;
import net.minecraftforge.registries.ForgeRegistries;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.HubReactorPlan.Delivery;

/** The receipt lives in the same vanilla player save as the inventory debit. Never credit an unsaved debit. */
final class HubReactorEscrow {
    private static final String KEY = "coint_reactor_pending_v1";

    record Ticket(Delivery delivery, CompoundTag saved, File file) {
        void verify() throws IOException {
            var disk = NbtIo.readCompressed(file).getCompound("ForgeData")
                    .getCompound(Player.PERSISTED_NBT_TAG).getCompound(KEY);
            if (!saved.equals(disk)) throw new IOException("Reactor debit not saved " + delivery.id());
        }
    }

    private static CompoundTag persisted(ServerPlayer player) {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
    }

    static boolean pending(ServerPlayer player) { return persisted(player).contains(KEY); }

    static String item(ItemStack stack) {
        var key = ForgeRegistries.ITEMS.getKey(stack.getItem());
        if (stack.isEmpty() || key == null || stack.hasTag()
                || !ItemStack.isSameItemSameTags(stack, new ItemStack(stack.getItem()))) return "";
        return key.toString();
    }

    private static PlayerDataStorage storage(ServerPlayer player) {
        // Forge 1.20.1 MinecraftServer.playerDataStorage. Avoid saveAll() on every contribution.
        return ObfuscationReflectionHelper.getPrivateValue(MinecraftServer.class, player.server, "f_129745_");
    }

    // A receipt contains a single item ID. Never mix interchangeable IDs in one debit.
    record Stock(String id, int count) {}

    static Stock stock(ServerPlayer player, HubReactorPlan.Material material) {
        Stock best = new Stock("", 0);
        for (String id : material.ids) {
            int count = 0;
            for (var stack : player.getInventory().items) {
                if (!stack.isEmpty() && id.equals(item(stack))) count += stack.getCount();
            }
            if (count > best.count()) best = new Stock(id, count);
        }
        return best;
    }

    static void take(ServerPlayer player, Delivery delivery, boolean inventory) {
        if (pending(player) || !delivery.player().equals(player.getUUID())) throw new IllegalStateException("Inventory changed");
        var sources = new ArrayList<ItemStack>();
        int available = 0;
        List<ItemStack> slots = inventory ? player.getInventory().items : List.of(player.getMainHandItem());
        for (var stack : slots) {
            if (!delivery.item().equals(item(stack))) continue;
            sources.add(stack);
            available += stack.getCount();
            if (available >= delivery.amount()) break;
        }
        if (available < delivery.amount() || delivery.amount() > sources.get(0).getMaxStackSize())
            throw new IllegalStateException("Inventory changed");
        // Resolve the version-specific storage hook before touching inventory.
        if (storage(player) == null) throw new IllegalStateException("No player data storage");
        var data = persisted(player);
        var receipt = new CompoundTag();
        receipt.putUUID("Operation", delivery.id());
        receipt.putUUID("Project", delivery.project());
        receipt.putString("Node", delivery.node());
        var author = delivery.author();
        receipt.putString("PlayerName", author.name());
        if (author.team() != null) {
            receipt.putUUID("Team", author.team());
            receipt.putString("TeamName", author.teamName());
        }
        receipt.put("Stack", sources.get(0).copyWithCount(delivery.amount()).save(new CompoundTag()));
        data.put(KEY, receipt);
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, data);
        int left = delivery.amount();
        for (var stack : sources) {
            int used = Math.min(left, stack.getCount());
            stack.shrink(used);
            left -= used;
        }
        changed(player);
    }

    static Ticket save(ServerPlayer player) {
        var receipt = persisted(player).getCompound(KEY).copy();
        var stack = ItemStack.of(receipt.getCompound("Stack"));
        var author = new HubReactorPlan.Author(receipt.contains("PlayerName") ? receipt.getString("PlayerName")
                : player.getGameProfile().getName(), receipt.hasUUID("Team") ? receipt.getUUID("Team") : null,
                receipt.getString("TeamName"));
        var op = new Delivery(receipt.getUUID("Operation"), receipt.getUUID("Project"), player.getUUID(),
                receipt.getString("Node"), item(stack), stack.getCount(), author);
        File file = player.server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(player.getStringUUID() + ".dat").toFile();
        storage(player).save(player);
        return new Ticket(op, receipt, file);
    }

    /** Never drop a refund into the world. If there is no space the receipt remains pending. */
    static boolean finish(ServerPlayer player, Ticket ticket, int accepted) {
        var data = persisted(player);
        if (!ticket.saved().equals(data.getCompound(KEY))) throw new IllegalStateException("Missing reactor receipt");
        int remainder = ticket.delivery().amount() - accepted;
        if (remainder < 0 || accepted < 0) throw new IllegalArgumentException("Invalid refund");
        if (remainder > 0) {
            ItemStack refund = ItemStack.of(ticket.saved().getCompound("Stack"));
            refund.setCount(remainder);
            var inventory = player.getInventory();
            int slot = inventory.getFreeSlot();
            for (int i = 0; i < inventory.items.size(); i++) {
                ItemStack stack = inventory.items.get(i);
                if (ItemStack.isSameItemSameTags(stack, refund) && stack.getCount() + remainder <= stack.getMaxStackSize()) {
                    slot = i;
                    break;
                }
            }
            if (slot < 0) return false;
            var target = inventory.items.get(slot);
            if (target.isEmpty()) inventory.setItem(slot, refund);
            else target.grow(remainder);
        }
        data.remove(KEY);
        changed(player);
        // A replay of a fully accepted receipt is harmless. Persist refunds alongside the cleared receipt now.
        if (remainder > 0) storage(player).save(player);
        return true;
    }

    private static void changed(ServerPlayer player) {
        player.getInventory().setChanged();
        player.inventoryMenu.broadcastChanges();
    }
}
