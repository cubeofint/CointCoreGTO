package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.HubOrbitLift;
import Crazer.cubeofinterest.cointcoregto.HubStationBoard;
import Crazer.cubeofinterest.cointcoregto.HubStationBoard.Pose;
import Crazer.cubeofinterest.cointcoregto.HubStationBoardNetwork;
import Crazer.cubeofinterest.cointcoregto.HubStationBoardNetwork.Layout;
import Crazer.cubeofinterest.cointcoregto.HubStationBoardNetwork.Result;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.EnumMap;
import java.util.Map;

/** Client-thread state. Preview overrides live data only while the editor owns the screen. */
@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,value=Dist.CLIENT)
public final class ClientHubBoards {
    private static ClientLevel station;
    private static Connection origin;
    private static Map<HubStationBoard,Pose> saved=Map.of();
    private static final EnumMap<HubStationBoard,ClientHubDisplay> displays=new EnumMap<>(HubStationBoard.class);
    private static ClientHubBoardEditor editor;
    private static int sequence,opening,fetch,saving;
    private static boolean ready;

    static Pose saved(HubStationBoard id) { return saved.getOrDefault(id,Pose.DEFAULT); }
    static Pose pose(HubStationBoard id) {
        return editor!=null && editor.selected==id ? editor.draft : saved(id);
    }
    static Vec3 center(HubStationBoard id) { return pose(id).move(id.center); }
    static ClientHubDisplay display(HubStationBoard id,AABB bounds,float unit) {
        var existing=displays.get(id);
        if (existing!=null) return existing;
        var result=new ClientHubDisplay(bounds,unit,pose(id));
        displays.put(id,result);
        return result;
    }

    static void invalidate() { displays.clear(); }
    static void closed(ClientHubBoardEditor screen) {
        if (screen==editor) { editor=null; invalidate(); }
    }
    static int save(HubStationBoard id,Pose before,Pose after) {
        saving=++sequence;
        HubStationBoardNetwork.save(saving,id,before,after);
        return saving;
    }

    private static void clear() {
        station=null; origin=null; saved=Map.of(); editor=null; opening=fetch=saving=0; ready=false;
        invalidate();
    }
    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) { clear(); }
    @SubscribeEvent public static void unload(LevelEvent.Unload event) {
        if (event.getLevel()==station) clear();
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase!=TickEvent.Phase.END) return;
        var mc=Minecraft.getInstance();
        if (station!=null && (station!=mc.level || origin!=ClientHub.connection())) clear();
        if (station==null && mc.player!=null && HubOrbitLift.station(mc.level)
                && HubStationBoardNetwork.supported(ClientHub.connection())) {
            station=mc.level;
            origin=ClientHub.connection();
            HubStationBoardNetwork.fetch(fetch=++sequence,false);
        }
        if (ready) {
            ready=false;
            if (mc.screen==null && station!=null && mc.player!=null && mc.player.isAlive()) {
                editor=new ClientHubBoardEditor(mc.player.getEyePosition(),mc.player.getLookAngle());
                mc.setScreen(editor);
            }
        }
    }

    static int edit() {
        var mc=Minecraft.getInstance();
        if (mc.player==null) return 0;
        if (station==null || mc.level!=station || !HubStationBoardNetwork.supported(origin)) {
            mc.player.displayClientMessage(Component.literal("Редактор доступен на обновлённой станции «Горизонт»."),false);
            return 0;
        }
        HubStationBoardNetwork.fetch(opening=++sequence,true);
        return 1;
    }

    public static void receive(Connection sender,Layout msg) {
        var mc=Minecraft.getInstance();
        if (sender!=origin || station==null || mc.level!=station || mc.player==null) return;
        if (msg.token()!=0 && msg.token()!=opening && msg.token()!=fetch && msg.token()!=saving) return;
        if (msg.token()==saving) saving=0;
        saved=msg.offsets();
        invalidate();
        if (msg.result()==Result.SYNC && msg.token()!=0) fetch=0;
        if (msg.result()==Result.DENIED) {
            opening=0;
            if (editor!=null) editor.onClose();
            mc.player.displayClientMessage(Component.literal("Для редактора нужен OP 3 или cointcoregto.station.admin."),false);
        } else if (msg.result()==Result.OPEN && msg.token()==opening) {
            opening=0;
            ready=true;
        } else if (editor!=null) editor.receive(msg);
    }
}
