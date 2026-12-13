package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.server.ServerLifecycleHooks;
import org.apache.logging.log4j.LogManager;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Only the two audit consumers see filtered arrays. Inventory and wallet code keep the originals. */
public final class TradeAudit {
    private static final class Tags {
        static final TagKey<Item> IGNORED = TagKey.create(Registries.ITEM,
                ResourceLocation.tryParse("cointcoregto:trade_audit_ignored"));
    }

    // The UI forwards the list from Report to its webhook unchanged. Never suppress ordinary score-zero reports.
    private static final List<String> OMIT = Collections.unmodifiableList(new ArrayList<>());

    private TradeAudit() {}

    public static ItemStack[] visible(ItemStack[] offer) {
        if (offer == null) return null;
        ItemStack[] filtered = offer;
        for (int i = 0; i < offer.length; i++) {
            ItemStack stack = offer[i];
            if (stack != null && !stack.isEmpty() && stack.is(Tags.IGNORED)) {
                if (filtered == offer) filtered = offer.clone();
                filtered[i] = ItemStack.EMPTY;
            }
        }
        return filtered;
    }

    public static boolean empty(ItemStack[] offer) {
        if (offer != null) {
            for (ItemStack stack : offer) if (stack != null && !stack.isEmpty()) return false;
        }
        return true;
    }

    // Coint_UI is optional. Resolve its record only when needed and fall back to standard reporting on API drift.
    private static final class EmptyReport {
        static final Object INSTANCE = create();

        private static Object create() {
            try {
                Class<?> report;
                try {
                    report = Class.forName("com.coint.economy.risk.TradeRisk$Report");
                } catch (ClassNotFoundException legacy) {
                    report = Class.forName("com.coint.ui.risk.TradeRisk$Report");
                }
                return report.getConstructor(int.class, List.class, int.class).newInstance(0, OMIT, 0);
            } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
                LogManager.getLogger("CointCoreGTO:TradeAudit").warn("Cannot omit empty trade reports", error);
                return null;
            }
        }
    }

    public static Object omittedReport() {
        return EmptyReport.INSTANCE;
    }

    public static boolean omitted(List<String> reasons) {
        return reasons == OMIT;
    }

    public static String title(String original, int score) {
        String prefix = ChatFormatting.stripFormatting(HubChat.prefix(ServerLifecycleHooks.getCurrentServer()));
        return title(prefix, original, score);
    }

    static String title(String prefix, String original, int score) {
        return prefix + (score >= 40 ? "⚠ Подозрительный обмен · " + score + "/100" : original);
    }

    public static boolean skip(ItemStack[] forA, ItemStack[] forB, long aCoins, long bCoins) {
        return aCoins == 0 && bCoins == 0 && empty(forA) && empty(forB);
    }
}
