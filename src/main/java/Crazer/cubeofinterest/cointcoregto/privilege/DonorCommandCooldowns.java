package Crazer.cubeofinterest.cointcoregto.privilege;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import com.mojang.brigadier.Command;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

public final class DonorCommandCooldowns {
    private static final String BYPASS = "cointcoregto.cooldown.bypass";
    private static final String COOLDOWNS_TAG = "cointcoregto_donor_cooldowns";

    private DonorCommandCooldowns() {}

    public static LiteralArgumentBuilder<CommandSourceStack> wrap(LiteralArgumentBuilder<CommandSourceStack> root) {
        String command = root.getLiteral();
        if (!command.equals("feed") && !command.equals("heal")) {
            return root;
        }

        Command<CommandSourceStack> self = root.getCommand();
        if (self != null) {
            root.executes(context -> run(context, command, self));
        }

        // FTBE registers a player argument on both commands. Apply the same timer to
        // its action while keeping the permission predicate for that argument.
        for (var child : root.getArguments()) {
            Command<CommandSourceStack> targeted = child.getCommand();
            if (child.getName().equals("player") && targeted != null) {
                root.then(child.createBuilder().executes(context -> run(context, command, targeted)));
            }
        }
        return root;
    }

    private static int run(CommandContext<CommandSourceStack> context, String command,
                           Command<CommandSourceStack> action) throws CommandSyntaxException {
        var source = context.getSource();
        var player = source.getPlayer();
        if (player == null || player.hasPermissions(2) || CointCoreGTO.hasPermissionNode(player, BYPASS)) {
            return action.run(context);
        }

        int seconds = CointCoreGTO.donorCooldownSeconds(command);
        if (seconds == 0) {
            return action.run(context);
        }

        CompoundTag playerData = player.getPersistentData();
        CompoundTag persisted = playerData.getCompound(Player.PERSISTED_NBT_TAG);
        CompoundTag cooldowns = persisted.getCompound(COOLDOWNS_TAG);
        long remaining = cooldowns.getLong(command) + seconds * 1000L - System.currentTimeMillis();
        if (remaining > 0) {
            source.sendFailure(Component.literal("Команда /" + command + " будет доступна через " + ((remaining + 999) / 1000) + " сек."));
            return 0;
        }

        int result = action.run(context);
        if (result > 0) {
            cooldowns.putLong(command, System.currentTimeMillis());
            persisted.put(COOLDOWNS_TAG, cooldowns);
            playerData.put(Player.PERSISTED_NBT_TAG, persisted);
        }
        return result;
    }
}
