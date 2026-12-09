package Crazer.cubeofinterest.cointcoregto.exchanger;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.client.GuiText.label;

public class ExchangerBlockItem extends BlockItem {
    public ExchangerBlockItem(Block block, Item.Properties properties) {
        super(block, properties);
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            @Nullable Level level,
            List<Component> tooltip,
            TooltipFlag flag
    ) {
        tooltip.add(label("exchanger.tooltip.description")
                .withStyle(ChatFormatting.GOLD));

        if (!net.minecraft.client.gui.screens.Screen.hasShiftDown()) {
            tooltip.add(
                    label("exchanger.tooltip.more", Component.literal("Shift").withStyle(ChatFormatting.YELLOW))
                            .withStyle(ChatFormatting.DARK_GRAY)
            );
            return;
        }

        tooltip.add(Component.empty());

        tooltip.add(label("exchanger.tooltip.seller_setup")
                .withStyle(ChatFormatting.AQUA));

        tooltip.add(
                Component.literal(" • ")
                        .withStyle(ChatFormatting.DARK_GRAY)
                        .append(label("exchanger.tooltip.left_slot")
                                .withStyle(ChatFormatting.YELLOW))
                        .append(label("exchanger.tooltip.product")
                                .withStyle(ChatFormatting.GRAY))
        );

        tooltip.add(
                Component.literal(" • ")
                        .withStyle(ChatFormatting.DARK_GRAY)
                        .append(label("exchanger.tooltip.right_slot")
                                .withStyle(ChatFormatting.YELLOW))
                        .append(label("exchanger.tooltip.price")
                                .withStyle(ChatFormatting.GRAY))
        );

        tooltip.add(Component.empty());

        tooltip.add(label("exchanger.tooltip.me_network")
                .withStyle(ChatFormatting.AQUA));

        tooltip.add(label("exchanger.tooltip.connect_me")
                .withStyle(ChatFormatting.GRAY));

        tooltip.add(label("exchanger.tooltip.me_stock")
                .withStyle(ChatFormatting.GRAY));

        tooltip.add(label("exchanger.tooltip.me_payment")
                .withStyle(ChatFormatting.GRAY));

        tooltip.add(Component.empty());

        tooltip.add(label("exchanger.tooltip.buyer_ae")
                .withStyle(ChatFormatting.LIGHT_PURPLE));

        tooltip.add(label("exchanger.tooltip.buyer_payment")
                .withStyle(ChatFormatting.GRAY));

        tooltip.add(label("exchanger.tooltip.buyer_delivery")
                .withStyle(ChatFormatting.GRAY));

        tooltip.add(label("exchanger.tooltip.buyer_terminal")
                .withStyle(ChatFormatting.GRAY));

        tooltip.add(Component.empty());

        tooltip.add(label("exchanger.tooltip.owner_permission")
                .withStyle(ChatFormatting.RED));
    }
}
