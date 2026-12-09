package Crazer.cubeofinterest.cointcoregto.compat.radio;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.client.GuiText.label;

public class CointTunerItem extends Item {
    public CointTunerItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            Level level,
            List<Component> tooltip,
            TooltipFlag flag
    ) {
        tooltip.add(label("radio.tooltip.tuner").withStyle(ChatFormatting.GOLD));
        tooltip.add(label("radio.tooltip.remember").withStyle(ChatFormatting.YELLOW));
        tooltip.add(label("radio.tooltip.link").withStyle(ChatFormatting.YELLOW));

        BlockPos stored = getStoredRadioPos(stack);

        if (stored != null) {
            tooltip.add(label("radio.tooltip.stored", posText(stored)).withStyle(ChatFormatting.GRAY));
        } else {
            tooltip.add(label("radio.tooltip.no_radio").withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        Level level = context.getLevel();
        Player player = context.getPlayer();
        ItemStack stack = context.getItemInHand();
        BlockPos clickedPos = context.getClickedPos();

        if (player == null) {
            return InteractionResult.PASS;
        }

        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }

        if (!(player instanceof ServerPlayer serverPlayer)) {
            return InteractionResult.SUCCESS;
        }

        BlockEntity clickedEntity = level.getBlockEntity(clickedPos);

        if (clickedEntity instanceof CointRadioBlockEntity radio) {
            if (!player.isShiftKeyDown()) {
                serverPlayer.displayClientMessage(
                        label("radio.tooltip.sneak"),
                        true
                );
                return InteractionResult.SUCCESS;
            }

            if (!CointRadioProtection.canUseRadio(serverPlayer, clickedPos, context.getHand())) {
                CointRadioProtection.denyWithMessage(serverPlayer);
                return InteractionResult.SUCCESS;
            }

            setStoredRadioPos(stack, clickedPos);

            serverPlayer.displayClientMessage(
                    label("radio.tooltip.remembered", posText(clickedPos)),
                    true
            );

            return InteractionResult.SUCCESS;
        }

        if (clickedEntity instanceof CointSpeakerBlockEntity speaker) {
            BlockPos radioPos = getStoredRadioPos(stack);

            if (radioPos == null) {
                serverPlayer.displayClientMessage(
                        label("radio.tooltip.remember_first"),
                        true
                );
                return InteractionResult.SUCCESS;
            }

            if (!level.isLoaded(radioPos)) {
                serverPlayer.displayClientMessage(
                        label("radio.tooltip.unloaded"),
                        true
                );
                return InteractionResult.SUCCESS;
            }

            if (!CointRadioProtection.canUseRadio(serverPlayer, clickedPos, context.getHand())) {
                CointRadioProtection.denyWithMessage(serverPlayer);
                return InteractionResult.SUCCESS;
            }

            BlockEntity radioEntity = level.getBlockEntity(radioPos);

            if (!(radioEntity instanceof CointRadioBlockEntity radio)) {
                serverPlayer.displayClientMessage(
                        label("radio.tooltip.removed"),
                        true
                );
                return InteractionResult.SUCCESS;
            }

            speaker.setRadioPos(radioPos);
            radio.addSpeaker(clickedPos);

            serverPlayer.displayClientMessage(
                    label("radio.tooltip.linked"),
                    true
            );

            return InteractionResult.SUCCESS;
        }

        return InteractionResult.PASS;
    }

    private static void setStoredRadioPos(ItemStack stack, BlockPos pos) {
        CompoundTag tag = stack.getOrCreateTag();

        tag.putInt("RadioX", pos.getX());
        tag.putInt("RadioY", pos.getY());
        tag.putInt("RadioZ", pos.getZ());
    }

    private static BlockPos getStoredRadioPos(ItemStack stack) {
        CompoundTag tag = stack.getTag();

        if (tag == null) {
            return null;
        }

        if (!tag.contains("RadioX") || !tag.contains("RadioY") || !tag.contains("RadioZ")) {
            return null;
        }

        return new BlockPos(
                tag.getInt("RadioX"),
                tag.getInt("RadioY"),
                tag.getInt("RadioZ")
        );
    }

    private static String posText(BlockPos pos) {
        return pos.getX() + " " + pos.getY() + " " + pos.getZ();
    }
}
