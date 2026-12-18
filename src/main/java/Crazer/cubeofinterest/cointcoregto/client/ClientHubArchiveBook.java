package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubArchiveNetwork;
import Crazer.cubeofinterest.cointcoregto.HubArchivePage;
import Crazer.cubeofinterest.cointcoregto.HubArchivePage.Field;
import Crazer.cubeofinterest.cointcoregto.HubOrbitLift;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.Connection;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Only published text belongs here. Editor drafts live on the screen that created them. */
@Mod.EventBusSubscriber(modid="cointcoregto", value=Dist.CLIENT)
public final class ClientHubArchiveBook {
    private static ClientLevel station;
    private static Connection origin;
    private static int sequence,fetch,saving;
    private static boolean operator;
    private static Map<HubArchivePage,Map<Field,String>> published=Map.of();

    static Map<Field,String> page(HubArchivePage page) { return published.getOrDefault(page,Map.of()); }
    static String hall(Field key) { return HubArchivePage.HALL.text(page(HubArchivePage.HALL),key); }
    static boolean editable() { return operator && station!=null && station==Minecraft.getInstance().level; }

    private static void clear() {
        station=null;
        origin=null;
        operator=false;
        fetch=saving=0;
        published=Map.of();
    }
    @SubscribeEvent public static void unload(LevelEvent.Unload e) { if (station==e.getLevel()) clear(); }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e) { clear(); }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent e) {
        if (e.phase!=TickEvent.Phase.END) return;
        var mc=Minecraft.getInstance();
        if (station!=null && (station!=mc.level || origin!=ClientHub.connection())) clear();
        if (station==null && mc.player!=null && HubOrbitLift.station(mc.level)
                && HubArchiveNetwork.supported(ClientHub.connection())) {
            station=mc.level;
            origin=ClientHub.connection();
            refresh();
        }
    }

    // Ask again on interaction so an operator change does not require reconnecting.
    static void refresh() {
        operator=false;
        if (station!=null && station==Minecraft.getInstance().level && HubArchiveNetwork.supported(origin))
            HubArchiveNetwork.fetch(fetch=++sequence);
    }

    static int save(HubArchivePage page,Map<Field,String> before,Map<Field,String> after) {
        if (!editable() || origin!=ClientHub.connection() || !HubArchiveNetwork.supported(origin)) return 0;
        HubArchiveNetwork.save(saving=++sequence,page,before,after);
        return saving;
    }

    public static void receive(Connection sender,HubArchiveNetwork.Book msg) {
        var mc=Minecraft.getInstance();
        if (sender!=origin || station==null || mc.level!=station || mc.player==null) return;
        if (msg.token()!=0 && msg.token()!=fetch && msg.token()!=saving) return;
        operator=msg.operator();
        published=msg.changes();
        if (msg.token()==fetch) fetch=0;
        if (msg.token()!=0 && msg.token()==saving) {
            saving=0;
            if (mc.screen instanceof ClientHubArchiveEditor editor) editor.receive(msg);
        }
    }
}
