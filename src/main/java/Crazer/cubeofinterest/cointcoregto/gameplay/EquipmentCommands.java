package Crazer.cubeofinterest.cointcoregto.gameplay;

import Crazer.cubeofinterest.cointcoregto.privilege.DonorCommandCooldowns;
import com.gregtechceu.gtceu.api.capability.GTCapabilityHelper;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.fml.ModList;
import top.theillusivec4.curios.api.CuriosApi;

import static Crazer.cubeofinterest.cointcoregto.CointCoreGTO.hasLuckPermsPermissionOnly;
import static net.minecraft.commands.Commands.literal;

final class EquipmentCommands {
    private static final String LAST_CHARGE = "cube_charge_last_used_ms";

    static void register(CommandDispatcher<CommandSourceStack> dispatcher, GameplayConfig config) {
        dispatcher.register(DonorCommandCooldowns.wrap(literal("repair")
                .requires(s -> hasLuckPermsPermissionOnly(s.getPlayer(), "command.repair"))
                .executes(c -> repair(c.getSource().getPlayerOrException(), false))
                .then(literal("all").executes(c -> repair(c.getSource().getPlayerOrException(), true)))));
        dispatcher.register(literal("charge").requires(s -> allowed(s.getPlayer(), "command.charge"))
                .executes(c -> charge(c.getSource().getPlayerOrException(), config)));
        dispatcher.register(literal("maxcharge").requires(s -> allowed(s.getPlayer(), "command.maxcharge"))
                .executes(c -> maxCharge(c.getSource().getPlayerOrException())));
    }

    private static boolean op(ServerPlayer player) {
        return player.server.getPlayerList().isOp(player.getGameProfile());
    }

    private static boolean allowed(ServerPlayer player, String node) {
        return player != null && (op(player) || hasLuckPermsPermissionOnly(player, node));
    }

    private static int repair(ServerPlayer player, boolean all) {
        if (!hasLuckPermsPermissionOnly(player, "command.repair")) return 0;
        var inventory = player.getInventory();
        int repaired = 0;
        for (int i = 0; i < (all ? inventory.getContainerSize() : 1); i++) {
            var stack = all ? inventory.getItem(i) : player.getMainHandItem();
            if (!stack.isEmpty() && stack.isDamageableItem() && stack.isDamaged()) {
                stack.setDamageValue(0);
                repaired++;
            }
        }
        player.inventoryMenu.broadcastChanges();
        player.sendSystemMessage(Component.literal(repaired == 0 ? "§eНечего чинить." :
                all ? "§aПочинено предметов: " + repaired : "§aПредмет в руке починен."));
        return repaired;
    }

    private static int charge(ServerPlayer player, GameplayConfig config) {
        if (!allowed(player, "command.charge")) return 0;
        boolean bypass = allowed(player, "cointcoregto.cooldown.bypass");
        long now = System.currentTimeMillis();
        long left = player.getPersistentData().getLong(LAST_CHARGE) + config.chargeCooldownSeconds() * 1000L - now;
        if (!bypass && left > 0) return fail(player, "§eДо следующей зарядки " + (left + 999) / 1000 + " сек.");
        var held = player.getMainHandItem();
        if (held.isEmpty()) return fail(player, "§cВозьмите предмет в руку.");
        var single = held.copyWithCount(1);
        var electric = GTCapabilityHelper.getElectricItem(single);
        if (electric == null || !electric.chargeable()) return fail(player, "§cЭтот предмет нельзя зарядить.");
        long missing = electric.getMaxCharge() - electric.getCharge();
        if (missing <= 0) return fail(player, "§eЭтот предмет уже полностью заряжен.");
        long amount = electric.charge(Math.min(missing, config.chargeEU()), Integer.MAX_VALUE, true, false);
        if (amount <= 0) return fail(player, "§cНе удалось зарядить предмет.");
        player.setItemInHand(InteractionHand.MAIN_HAND, single);
        String message = "§aПредмет заряжен на " + amount + " EU.";
        if (held.getCount() > 1) {
            var rest = held.copyWithCount(held.getCount() - 1);
            player.getInventory().add(rest);
            if (!rest.isEmpty()) {
                player.drop(rest, false);
                message += " §eОстаток стака выпал рядом.";
            }
        }
        if (!bypass) player.getPersistentData().putLong(LAST_CHARGE, now);
        player.inventoryMenu.broadcastChanges();
        player.displayClientMessage(Component.literal(message), true);
        return 1;
    }

    private static int fail(ServerPlayer player, String message) {
        player.displayClientMessage(Component.literal(message), true);
        return 0;
    }

    private static int fill(ItemStack stack) {
        if (stack.isEmpty() || stack.getCount() != 1) return 0;
        var electric = GTCapabilityHelper.getElectricItem(stack);
        return electric != null && electric.chargeable()
                && electric.charge(Long.MAX_VALUE, Integer.MAX_VALUE, true, false) > 0 ? 1 : 0;
    }

    private static int maxCharge(ServerPlayer player) {
        if (!allowed(player, "command.maxcharge")) return 0;
        int charged = 0;
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) charged += fill(inventory.getItem(i));
        if (ModList.get().isLoaded("curios")) {
            var curios = CuriosApi.getCuriosInventory(player).resolve().orElse(null);
            if (curios != null) {
                var slots = curios.getEquippedCurios();
                for (int i = 0; i < slots.getSlots(); i++) charged += fill(slots.getStackInSlot(i));
            }
        }
        player.inventoryMenu.broadcastChanges();
        player.displayClientMessage(Component.literal(charged > 0 ?
                "§aПолностью заряжено предметов: " + charged : "§eНечего заряжать."), true);
        return charged;
    }
}
