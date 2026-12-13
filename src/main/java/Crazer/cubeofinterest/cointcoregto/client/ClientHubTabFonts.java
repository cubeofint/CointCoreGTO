package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientReloadListenersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.apache.logging.log4j.LogManager;

import java.util.List;
import java.util.Locale;

/** Optional Coint_UI faces for the roster only. No ModernUI types in client or server signatures. */
@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class ClientHubTabFonts {
    private static final String MUI = "com.coint.ui.client.mui.";
    private static Style body = Style.EMPTY;
    private static Style heading = Style.EMPTY;

    private ClientHubTabFonts() {}

    static Style body() { return body; }
    static Style heading() { return heading; }

    @SubscribeEvent
    public static void register(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener((ResourceManagerReloadListener) manager -> ClientHubTab.invalidate());
        try {
            // ModernUI copies its registered families into the MC font map during each resource reload.
            // Register before the initial one, never on a render tick.
            Class<?> ui = Class.forName(MUI + "MuiUi", false, ClientHubTabFonts.class.getClassLoader());
            Class<?> engine = Class.forName("icyllis.modernui.mc.text.TextLayoutEngine");
            Object manager = Class.forName("icyllis.modernui.mc.FontResourceManager").getMethod("getInstance").invoke(null);
            if (!engine.isInstance(manager)) return;
            Object regular;
            Object bold;
            try {
                var tektur = ui.getMethod("tektur");
                var tekturBold = ui.getMethod("tekturBold");
                regular = tektur.invoke(null);
                bold = tekturBold.invoke(null);
            } catch (NoSuchMethodException legacy) {
                Class<?> fonts = Class.forName(MUI + "MuiFonts");
                regular = fonts.getMethod("preview", String.class).invoke(null, "coint:tektur");
                try {
                    bold = fonts.getMethod("load", String.class).invoke(null, "/assets/coint_ui/fonts/Tektur-SemiBold.ttf");
                } catch (NoSuchMethodException previewOnly) {
                    bold = regular;
                }
            }
            ResourceLocation normalId = registerFace(manager, regular);
            ResourceLocation boldId = bold == regular ? normalId : registerFace(manager, bold);
            body = Style.EMPTY.withFont(normalId);
            heading = normalId.equals(boldId) ? body.withBold(true) : Style.EMPTY.withFont(boldId);
            LogManager.getLogger("CointCoreGTO:TAB").info("Registered TAB fonts {} and {}", normalId, boldId);
        } catch (ClassNotFoundException absent) {
            // The core mod also runs without Coint_UI or ModernUI.
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            LogManager.getLogger("CointCoreGTO:TAB").warn("Tektur unavailable, using default TAB font", error);
        }
    }

    private static ResourceLocation registerFace(Object manager, Object face) throws ReflectiveOperationException {
        var families = (List<?>) face.getClass().getMethod("getFamilies").invoke(face);
        Object family = families.get(0);
        String name = (String) family.getClass().getMethod("getFamilyName").invoke(family);
        // MuiFonts returns a default typeface if the requested file was missing.
        if (!name.startsWith("Tektur")) throw new IllegalStateException("Unexpected family " + name);
        manager.getClass().getMethod("onFontRegistered", family.getClass()).invoke(manager, family);
        // Use the same ID as TextLayoutEngine.onFontRegistered (SemiBold is named "Tektur SBold").
        return ResourceLocation.fromNamespaceAndPath("modernui", name.toLowerCase(Locale.ROOT).replace(' ', '-'));
    }
}
