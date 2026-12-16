package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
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
import java.util.UUID;
import java.util.function.IntSupplier;

import static Crazer.cubeofinterest.cointcoregto.HubReactorPlan.Delivery;

/** The receipt lives in the same vanilla player save as the inventory debit. Never credit an unsaved debit. */
final class HubReactorEscrow {
    private static final String KEY = "coint_reactor_pending_v1";
    private static final String RETURN = "coint_reactor_me_return_v1";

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

    static boolean matches(HubReactorMaterial mat, String id, ItemStack stack) {
        if (mat.liquid() || id.isEmpty() || !HubReactorMaterial.valid(id)) return false;
        if (mat.id().equals(id) || mat.id().equals(HubReactorMaterial.STEEL) && id.equals(HubReactorMaterial.OTHER_STEEL))
            return true;
        return !mat.tag().isEmpty() && stack.is(net.minecraft.tags.TagKey.create(
                net.minecraft.core.registries.Registries.ITEM,net.minecraft.resources.ResourceLocation.tryParse(mat.tag())));
    }

    static String validate(HubReactorRules before, HubReactorRules after, boolean lobby) {
        // The lite hub has no item registry for project parts. Only the exact built-in
        // untagged preset is known here. Additional materials still need a game node.
        var standard = lobby && after.phased() ? HubReactorPhase.manifest(false) : java.util.List.<HubReactorMaterial>of();
        for (int section=0;section<after.bills().size();section++) {
            var old=before.bills().get(section);
            for (var row:after.bills().get(section)) {
                if (row.resonance()) continue;
                if (row.id().equals("cointcoregto:umbra_crystal"))
                    return "Для Умбры используется общая цель в хабе";
                if (old.stream().anyMatch(row::sameItem)) continue;
                if (section==HubReactorChain.REACTOR.ordinal() && standard.stream().anyMatch(row::sameItem)) continue;
                if (row.liquid()) {
                    var fluid=ForgeRegistries.FLUIDS.getValue(net.minecraft.resources.ResourceLocation.tryParse(
                            HubReactorMaterial.registryId(row.id())));
                    if (fluid==null || fluid==net.minecraft.world.level.material.Fluids.EMPTY
                            || !fluid.defaultFluidState().isSource())
                        return lobby ? "Добавьте жидкость на Normal или Expert" : "Жидкость недоступна · "+row.label();
                    continue;
                }
                var key=net.minecraft.resources.ResourceLocation.tryParse(row.id());
                var value=ForgeRegistries.ITEMS.getValue(key);
                boolean steel=row.id().equals(HubReactorMaterial.STEEL);
                if (steel && (value==null || value==net.minecraft.world.item.Items.AIR))
                    value=ForgeRegistries.ITEMS.getValue(net.minecraft.resources.ResourceLocation.tryParse(HubReactorMaterial.OTHER_STEEL));
                if (value==null || item(new ItemStack(value)).isEmpty())
                    return lobby ? "Добавьте предмет из мода на Normal или Expert" : "Предмет недоступен для сдачи · "+row.id();
                var stack=new ItemStack(value);
                if (!row.tag().isEmpty() && stack.getTags().noneMatch(t->t.location().toString().equals(row.tag())))
                    return "Тег не найден у предмета на сервере · #"+row.tag();
            }
        }
        return "";
    }

    static Stock stock(ServerPlayer player, HubReactorMaterial material) {
        if (material.requiresZenith()) return new Stock("",0);
        Stock best=new Stock("",0);
        var counts=new java.util.LinkedHashMap<String,Integer>();
        for (var stack:player.getInventory().items) {
            if (stack.isEmpty()) continue;
            String id=item(stack);
            if (HubReactorMaterial.projectComponent(id) || !matches(material,id,stack)) continue;
            int n=counts.merge(id,stack.getCount(),Integer::sum);
            if (stack.getMaxStackSize()<64) n=Math.min(n,stack.getMaxStackSize());
            if (n>best.count() || n==best.count() && id.equals(material.id())) best=new Stock(id,n);
        }
        return best;
    }

    static void take(ServerPlayer player, Delivery delivery, boolean inventory) {
        if (pending(player) || !delivery.player().equals(player.getUUID()) || delivery.network()
                || HubReactorMaterial.projectComponent(delivery.item()) || HubReactorMaterial.projectComponent(delivery.requirement()))
            throw new IllegalStateException("Inventory changed");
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
        var receipt = header(delivery);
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

    private static CompoundTag header(Delivery delivery) {
        var receipt = new CompoundTag();
        receipt.putUUID("Operation", delivery.id());
        receipt.putUUID("Project", delivery.project());
        receipt.putString("Node", delivery.node());
        receipt.putString("Requirement",delivery.requirement());
        if (delivery.network()) receipt.putByte("FlightTier",(byte)delivery.flightTier());
        receipt.putString("MatchTag",delivery.tag());
        var author = delivery.author();
        receipt.putString("PlayerName", author.name());
        if (author.team() != null) {
            receipt.putUUID("Team", author.team());
            receipt.putString("TeamName", author.teamName());
        }
        return receipt;
    }

    // Never squeeze a bulk amount into ItemStack's byte Count. Replays use this same receipt
    // even if the player logs out, the block is unloaded or the network is now offline.
    // Keep the original NBT head for old single-line receipts. Advance only after a checked
    // SQL result, and preserve the original order when more than one line needs a refund.
    private static final String FOLLOWING = "Following";
    static void append(CompoundTag data, String key, CompoundTag line) {
        if (!data.contains(key)) {
            data.put(key,line);
            return;
        }
        var head=data.getCompound(key);
        if (!head.contains(FOLLOWING)) head.put(FOLLOWING,new ListTag());
        head.getList(FOLLOWING,Tag.TAG_COMPOUND).add(line);
    }

    static void advance(CompoundTag data, String key) {
        var queue=data.getCompound(key).getList(FOLLOWING,Tag.TAG_COMPOUND);
        if (queue.isEmpty()) data.remove(key);
        else {
            var next=queue.getCompound(0);
            queue.remove(0);
            if (!queue.isEmpty()) next.put(FOLLOWING,queue);
            data.put(key,next);
        }
    }

    static int takeNetwork(ServerPlayer player, Delivery delivery, UUID owner, IntSupplier extract, boolean first) {
        if (!delivery.network() || !delivery.player().equals(player.getUUID()) || pending(player)==first
                || refund(player)!=null || storage(player)==null) throw new IllegalStateException("ME receipt not ready");
        var receipt=header(delivery);
        receipt.putString("NetworkResource",delivery.item());
        receipt.putUUID("ReceiverOwner",owner);
        int taken=extract.getAsInt();
        if (taken==0) return 0;
        if (taken<0 || taken>delivery.amount()) throw new IllegalStateException("Invalid AE2 extraction");
        receipt.putInt("Units",taken);
        var data=persisted(player);
        append(data,KEY,receipt);
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG,data);
        return taken;
    }

    record Refund(UUID owner,String resource,int units) {}
    static Refund refund(ServerPlayer player) {
        var data=persisted(player);
        if (!data.contains(RETURN)) return null;
        var tag=data.getCompound(RETURN);
        return new Refund(tag.getUUID("ReceiverOwner"),tag.getString("NetworkResource"),tag.getInt("Units"));
    }
    static int restore(ServerPlayer player, Refund expected, IntSupplier insert) {
        if (!expected.equals(refund(player)) || pending(player) || storage(player)==null)
            throw new IllegalStateException("ME refund changed");
        int restored=insert.getAsInt();
        if (restored<0 || restored>expected.units()) throw new IllegalStateException("Invalid AE2 insertion");
        if (restored==0) return 0;
        var data=persisted(player);
        if (restored==expected.units()) advance(data,RETURN);
        else data.getCompound(RETURN).putInt("Units",expected.units()-restored);
        storage(player).save(player);
        return restored;
    }

    static Ticket save(ServerPlayer player) {
        var receipt = persisted(player).getCompound(KEY).copy();
        boolean me=receipt.contains("NetworkResource");
        var stack = me ? ItemStack.EMPTY : ItemStack.of(receipt.getCompound("Stack"));
        var author = new HubReactorPlan.Author(receipt.contains("PlayerName") ? receipt.getString("PlayerName")
                : player.getGameProfile().getName(), receipt.hasUUID("Team") ? receipt.getUUID("Team") : null,
                receipt.getString("TeamName"));
        var op = new Delivery(receipt.getUUID("Operation"), receipt.getUUID("Project"), player.getUUID(),
                receipt.getString("Node"), me?receipt.getString("NetworkResource"):item(stack),
                me?receipt.getInt("Units"):stack.getCount(), author,
                receipt.contains("Requirement") ? receipt.getString("Requirement") : HubReactorPlan.Material.find(item(stack)).ids.get(0),
                receipt.getString("MatchTag"),me,me?receipt.getByte("FlightTier"):-1);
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
        if (ticket.delivery().network()) {
            if (remainder>0) {
                var refund=ticket.saved().copy();
                refund.remove(FOLLOWING);
                refund.putInt("Units",remainder);
                append(data,RETURN,refund);
            }
            advance(data,KEY);
            storage(player).save(player);
            return true;
        }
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
