package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.ZenithTier;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;

import java.util.List;
import java.util.Locale;

/** A passive core for one Zenith stage. */
public final class ZenithUpgrade extends Block {
    private final ZenithTier tier;

    public static String path(ZenithTier tier) {
        return "project_zenith_" + tier.name().toLowerCase(Locale.ROOT);
    }

    public ZenithUpgrade(ZenithTier tier) {
        super(Properties.of().strength(4, 8).sound(SoundType.METAL).lightLevel(state -> 8));
        this.tier = tier;
    }

    public ZenithTier tier() { return tier; }

    @Override public void appendHoverText(ItemStack stack, BlockGetter level, List<Component> lines, TooltipFlag flag) {
        boolean stock = StructureForms.active(path(tier)) == null;
        if (stock) {
            int height = ZenithLayout.FIRST_CORE + ZenithLayout.STAGE_HEIGHT * (tier.ordinal() - 1);
            lines.add(Component.translatable("project.zenith.upgrade.core", tier.ordinal(), height)
                    .withStyle(ChatFormatting.GRAY));
        }
        lines.add(Component.translatable("project.zenith.terminal.module", tier.ordinal()).withStyle(ChatFormatting.AQUA));
        if (stock) lines.add(Component.translatable("project.zenith.upgrade.position").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable("project.zenith.upgrade.flight", tier.label(), tier.ticks() / 20, tier.slots())
                .withStyle(style -> style.withColor(tier.color())));
        lines.add(Component.translatable("project.zenith.upgrade.capacity", amount(tier.items()), amount(tier.fluid()))
                .withStyle(ChatFormatting.GRAY));
        if (tier.automatic()) {
            lines.add(Component.translatable("project.zenith.upgrade.auto").withStyle(ChatFormatting.GREEN));
        }
    }

    private static String amount(int value) {
        return String.format(Locale.ROOT, "%,d", value).replace(',', ' ');
    }
}
