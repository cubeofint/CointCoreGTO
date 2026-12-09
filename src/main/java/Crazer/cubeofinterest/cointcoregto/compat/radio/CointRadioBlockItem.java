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

public class CointRadioBlockItem extends BlockItem {
    public CointRadioBlockItem(Block block, Item.Properties properties) {
        super(block, properties);
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            Level level,
            List<Component> tooltip,
            TooltipFlag flag
    ) {
        tooltip.add(label("radio.tooltip.radio")
                .withStyle(ChatFormatting.GOLD));
        tooltip.add(label("radio.tooltip.open")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(label("radio.tooltip.next")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(label("radio.tooltip.toggle")
                .withStyle(ChatFormatting.GRAY));
        tooltip.add(label("radio.tooltip.formats")
                .withStyle(ChatFormatting.DARK_AQUA));
    }
}
