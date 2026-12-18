package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetCarriedItemPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraftforge.registries.RegistryObject;

import static Crazer.cubeofinterest.cointcoregto.HubResonanceRhythm.Profile;

/** The stack is loaned for this visit. Ownership and all rewards live in the project database. */
public final class HubResonanceTool extends Item {
    private static final DeferredRegister<Item> ITEMS=DeferredRegister.create(ForgeRegistries.ITEMS,CointCoreGTO.MODID);
    private static final RegistryObject<Item> PRACTICE=ITEMS.register("umbra_pickaxe",()->new HubResonanceTool(Rarity.UNCOMMON));
    private static final RegistryObject<Item> TUNED=ITEMS.register("umbra_tuning_fork",()->new HubResonanceTool(Rarity.EPIC));
    private static final String OWNER="UmbraVisitor";

    public static void register(IEventBus bus) { ITEMS.register(bus); }
    private HubResonanceTool(Rarity rarity) { super(new Properties().stacksTo(1).rarity(rarity)); }
    @Override public boolean onDroppedByPlayer(ItemStack stack, Player player) { return !loan(stack); }
    @Override public boolean canFitInsideContainerItems() { return false; }
    @Override public boolean isFoil(ItemStack stack) {
        return stack.hasTag() && (stack.getTag().getInt("Mastery")>=5 || stack.getTag().getBoolean("UmbraCharged"));
    }
    static void glow(ServerPlayer player,boolean on) {
        var inv=player.getInventory();
        for (int i=0;i<inv.getContainerSize();i++) {
            var stack=inv.getItem(i);
            if (!loan(stack) || stack.getTag().getBoolean("UmbraCharged")==on) continue;
            if (on) stack.getTag().putBoolean("UmbraCharged",true);
            else stack.getTag().remove("UmbraCharged");
            player.inventoryMenu.broadcastChanges();
        }
    }

    public static ItemStack stack(Profile profile) {
        var stack=new ItemStack((profile.forged()?TUNED:PRACTICE).get());
        if (profile.forged()) {
            stack.getOrCreateTag().putInt("Mastery",profile.level());
            stack.setHoverName(Component.literal("Камертон · Ур. "+profile.level()+" · +"+profile.bonus()+"%"));
        }
        return stack;
    }

    static boolean loan(ItemStack stack) {
        return stack.getItem() instanceof HubResonanceTool && stack.hasTag() && stack.getTag().hasUUID(OWNER);
    }
    static boolean equipped(Player player,Profile profile) {
        var held=player.getMainHandItem();
        return loan(held) && held.is(profile.forged()?TUNED.get():PRACTICE.get())
                && player.getUUID().equals(held.getTag().getUUID(OWNER));
    }
    static int freeSlot(ServerPlayer player) {
        var inv=player.getInventory();
        for (int n=0;n<9;n++) {
            int slot=(inv.selected+n)%9;
            if (inv.getItem(slot).isEmpty()) return slot;
        }
        return -1;
    }
    static boolean give(ServerPlayer player,Profile profile) {
        int slot=freeSlot(player);
        if (slot<0) return false;
        var stack=stack(profile);
        stack.getOrCreateTag().putUUID(OWNER,player.getUUID());
        player.getInventory().setItem(slot,stack);
        player.getInventory().selected=slot;
        player.inventoryMenu.broadcastChanges();
        player.connection.send(new ClientboundSetCarriedItemPacket(slot));
        return true;
    }
    static void refresh(ServerPlayer player,Profile profile) {
        var inv=player.getInventory();
        for (int i=0;i<inv.getContainerSize();i++) if (loan(inv.getItem(i))) {
            var stack=stack(profile);
            stack.getOrCreateTag().putUUID(OWNER,player.getUUID());
            inv.setItem(i,stack);
            player.inventoryMenu.broadcastChanges();
            return;
        }
    }
    static void clear(ServerPlayer player) {
        var inv=player.getInventory();
        for (int i=0;i<inv.getContainerSize();i++) if (loan(inv.getItem(i))) inv.setItem(i,ItemStack.EMPTY);
        var grid=player.inventoryMenu.getCraftSlots();
        for (int i=0;i<grid.getContainerSize();i++) if (loan(grid.getItem(i))) grid.setItem(i,ItemStack.EMPTY);
        if (loan(player.containerMenu.getCarried())) player.containerMenu.setCarried(ItemStack.EMPTY);
        player.inventoryMenu.broadcastChanges();
    }
}
