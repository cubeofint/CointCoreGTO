package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubOrbitLift;
import Crazer.cubeofinterest.cointcoregto.HubStationBoard;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;

import static Crazer.cubeofinterest.cointcoregto.client.ClientHubHorizonArt.Canvas;

/** Suspend the signs at the front of the cabin roofs. The original boards at Z=112 are behind the lifts. */
enum ClientHubDestination implements ClientHubPanel {
    NEAR(HubOrbitLift.NORMAL, "NORMAL", "Ближний контур", 0xff41e3ff, 0xffc7eaff, 0xff0a2439,
            "Стабильная, щедрая сторона Шва. Материя ровная, ресурсы в изобилии, среда терпимая.",
            "Путь для тех, кто строит, исследует и хочет дойти до конца."),
    DEEP(HubOrbitLift.EXPERT, "EXPERT", "Глубокий контур", 0xffff993e, 0xffffddb0, 0xff341e1c,
            "Глубина. Материя плотнее и злее, ресурсный слой беднее, среда враждебнее, технологии дороже.",
            "Путь для тех, кому мало.");

    private static final ClientHubDestination[] ALL = values();
    static final float UNIT = 1/27f;
    private static final int W = 540, H = 140;
    final HubOrbitLift pad;
    final String name, contour, description, path;
    final int accent, light, tint;
    final AABB panel;

    ClientHubDestination(HubOrbitLift pad, String name, String contour, int accent, int light, int tint,
                         String description, String path) {
        this.pad = pad;
        this.name = name;
        this.contour = contour;
        this.accent = accent;
        this.light = light;
        this.tint = tint;
        this.description = description;
        this.path = path;
        double center = .5 + Math.copySign(19.5,pad.x);
        double y = HubOrbitLift.DECK + 7.5;
        panel = new AABB(center-W*UNIT/2,y,121.46,center+W*UNIT/2,y+H*UNIT,121.54);
    }

    static ClientHubDestination of(HubOrbitLift pad) {
        return pad == HubOrbitLift.NORMAL ? NEAR : DEEP;
    }

    static void render(RenderLevelStageEvent event, ClientLevel world, Vec3 eye) {
        for (var destination : ALL) {
            var id=destination==NEAR?HubStationBoard.NORMAL:HubStationBoard.EXPERT;
            var display=ClientHubBoards.display(id,destination.panel,UNIT);
            if (display.distance(eye)>128*128 || !event.getFrustum().isVisible(display.bounds)
                    || !destination.pad.installed(world) && ClientHubBoards.pose(id).equals(HubStationBoard.Pose.DEFAULT)) continue;
            ClientHubBoard.worldPanel(event,display,destination);
        }
    }

    private static void rect(Canvas g,int x,int y,int w,int h,int color) {
        g.quad(x,y,x,y+h,x+w,y+h,x+w,y,color);
    }

    @Override public void glass(Canvas g) {
        rect(g,0,0,W,H,0xff040a13);
        rect(g,3,3,W-6,H-6,tint);
        rect(g,5,5,W-10,H-10,0xff081320);
        rect(g,5,91,W-10,44,tint);
        rect(g,0,0,W,3,accent);
        rect(g,0,H-2,W,2,accent);
        for (int i=0;i<2;i++) {
            int side = 1-2*i, edge = i*W;
            int x = edge+side*22;
            rect(g,edge+side*6,7,side*27,2,light);
            rect(g,edge+side*6,7,side*2,16,light);
            rect(g,x,111,side*64,1,accent);
            for (int j=0;j<2;j++) {
                int a = x+side*j*16, b = a+side*12;
                int color = j==1 ? accent : light;
                g.quad(a,33,a+side*7,33,b+side*7,50,b,50,color);
                g.quad(b,50,b+side*7,50,a+side*7,67,a,67,color);
            }
        }
    }

    @Override public void ink(Canvas g) {
        g.label(name,66,13,W-132,8.35f,accent,true,1);
        g.label(contour,91,97,W-182,3.54f,light,false,1);
    }
}
