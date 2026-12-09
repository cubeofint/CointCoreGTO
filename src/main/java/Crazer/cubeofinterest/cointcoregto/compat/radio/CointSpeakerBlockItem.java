package Crazer.cubeofinterest.cointcoregto.compat.radio;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.client.GuiText.label;

public class CointSpeakerBlockItem extends BlockItem {
    public CointSpeakerBlockItem(Block block, Item.Properties properties) {
        super(block, properties);
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            Level level,
            List<Component> tooltip,
            TooltipFlag flag
    ) {
        tooltip.add(label("radio.tooltip.speaker")
                .withStyle(ChatFormatting.GOLD));
        tooltip.add(label("radio.tooltip.speaker_radius")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(label("radio.tooltip.speaker_link")
                .withStyle(ChatFormatting.YELLOW));
    }
}
