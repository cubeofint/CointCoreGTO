package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubGuide;
import Crazer.cubeofinterest.cointcoregto.HubOrbitLift;
import Crazer.cubeofinterest.cointcoregto.HubReactorChain;
import Crazer.cubeofinterest.cointcoregto.HubReactorPhase;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.commands.Commands;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

import static Crazer.cubeofinterest.cointcoregto.client.ClientHubRoute.Target;
import static java.lang.Math.*;

/** Personal station handbook. Server snapshots are scoped to one play connection. */
@Mod.EventBusSubscriber(modid="cointcoregto", value=Dist.CLIENT)
public final class ClientHubGuide extends Screen {
    private static final int W=528,H=304, ICE=0xff56e5ff, MINT=0xff5fe9b9, INK=0xffedf6ff, MUTED=0xff9bb4d3;
    private static Connection origin;
    private static HubGuide.Progress current;
    private static boolean requested;
    private final Screen parent;
    private HubGuide page;
    private float scale, left, top;
    private long opened;

    public static void receive(Connection from, HubGuide.Progress progress) {
        if (from != null && from == ClientHub.connection() && from.isConnected()) {
            origin = from;
            current = progress;
        }
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        origin = null;
        current = null;
        requested = false;
    }

    @SubscribeEvent public static void commands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("stationguide").executes(c -> {
            requested = true;
            return 1;
        }));
    }

    @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event) {
        if (!requested || event.phase != TickEvent.Phase.END) return;
        requested = false;
        var mc = Minecraft.getInstance();
        if (mc.player != null && mc.level != null) mc.setScreen(new ClientHubGuide(null));
    }

    private static HubGuide.Progress progress() {
        return origin == ClientHub.connection() ? current : null;
    }

    ClientHubGuide(Screen parent) {
        super(Component.literal("Бортовой терминал"));
        this.parent = parent;
        page = nextPage(progress());
        opened=Util.getMillis();
    }

    static HubGuide nextPage(HubGuide.Progress state) {
        if (state==null) return HubGuide.ARRIVAL;
        // Demo runs have no repair objective. Keep its page available for reference.
        for (HubGuide entry:HubGuide.ALL)
            if (!state.done(entry) && !(state.demo() && entry==HubGuide.REPAIR)) return entry;
        return HubGuide.LAUNCH;
    }

    private String description(HubGuide.Progress state) {
        if (page==HubGuide.ARRIVAL && state!=null && state.done(HubGuide.LAUNCH))
            return "«Аврора» запущена. На стене инженеров можно увидеть вклад команд, а в чёрном ящике — прочитать записи экипажа «Гелиоса».";
        if (page==HubGuide.REPAIR && state!=null && (state.demo() || state.done(page)))
            return state.demo()?"В демо ремонт «Параллакса» не требуется. Врата открывает администратор.":
                    "Инженеры Normal и Expert восстановили «Параллакс». Приём деталей у Игоря Соколова завершён.";
        if (page==HubGuide.UMBRA) {
            String access=state!=null && (state.demo() || state.done(HubGuide.REPAIR)) ?
                    "На станции" : "После ремонта на станции";
            return access+" введите /resonance warp. Освободите ячейку на панели быстрого доступа для кирки. Нажмите ЛКМ по жиле, чтобы начать серию.";
        }
        return page.description;
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override protected void init() {
        scale=min(1.08f,min(width*.9f/W,height*.89f/H));
        left=(width-W*scale)/2;
        top=(height-H*scale)/2;
    }

    private int tint() {
        return switch (page) {
            case ARCHIVE, REPAIR, UMBRA, SMITH -> 0xffc7a2ff;
            case PRESS, ZENITH, CARGO -> 0xffffb557;
            default -> ICE;
        };
    }
    private void label(GuiGraphics g,String value,int x,int y,int width,float size,int ink,boolean center) {
        var text=Component.literal(value).withStyle(size>1 ? ClientHubTabFonts.heading() : ClientHubTabFonts.body());
        int length=font.width(text);
        float s=min(size,(float)width/max(1,length));
        var p=g.pose();
        p.pushPose();
        p.translate(x+(center?(width-length*s)/2:0),y-4*s,0);
        p.scale(s,s,1);
        g.drawString(font,text,0,0,ink,false);
        p.popPose();
    }
    private void paragraph(GuiGraphics g,String text,int y,int color) {
        var lines=font.split(Component.literal(text).withStyle(ClientHubTabFonts.body()),333);
        float s=min(1,4f/max(1,lines.size()));
        g.pose().pushPose();
        g.pose().translate(176,y,0);
        g.pose().scale(s,s,1);
        for (int i=0;i<lines.size();i++) g.drawString(font,lines.get(i),0,11*i,color,false);
        g.pose().popPose();
    }
    private record Action(String label, Runnable run) {}

    private Action route(Target target) {
        return new Action("Маршрут · "+target.title, () -> ClientHubNavigation.start(target));
    }
    private Action command(String title,String command) {
        return new Action(title,()->{
            minecraft.setScreen(null);
            if (minecraft.player!=null) minecraft.player.connection.sendCommand(command);
        });
    }
    private Action action(boolean second) {
        boolean station=HubOrbitLift.station(minecraft.level);
        if (page==HubGuide.REPAIR && !second) {
            var state=progress();
            if (state!=null && state.demo()) return command("Состояние врат","resonance");
            return state!=null && state.done(page) ? command("Расписание","resonance") : command("Ход ремонта","resonance repair");
        }
        if (station && page==HubGuide.UMBRA && second) return command("К вратам","resonance warp");
        if (station && (page==HubGuide.PLANET || page==HubGuide.PRESS || page==HubGuide.ZENITH))
            return route(second ? Target.EXPERT : Target.NORMAL);
        if (station && page==HubGuide.CARGO) return route(second ? Target.DOCK_E : Target.DOCK_N);
        if (second) return command("Открыть проект","project");
        if (station) return switch (page) {
            case ARRIVAL -> route(progress()!=null && progress().done(HubGuide.LAUNCH) ? Target.MEMORIAL : Target.REACTOR);
            case ARCHIVE -> route(Target.HELIOS);
            case UMBRA -> route(Target.GATE);
            case SMITH -> command("В кузницу","resonance forge");
            case BUILD, LAUNCH -> route(Target.REACTOR);
            default -> null;
        };
        if (page==HubGuide.UMBRA) return command("Расписание","resonance");
        if (page==HubGuide.LAUNCH && progress()!=null && progress().done(page)) return command("Повтор запуска","project watch");
        return null;
    }
    private int hit(double mx,double my) {
        double x=(mx-left)/scale,y=(my-top)/scale;
        if (x>=493 && x<517 && y>=8 && y<32) return 11;
        if (x>=12 && x<159 && y>=45 && y<287) return (int)((y-45)/22);
        if (y>=267 && y<292) {
            if (x>=170 && x<336 && action(false)!=null) return 12;
            if (x>=342 && x<516) return 13;
        }
        return -1;
    }
    private void select(int i) {
        if (i<0 || i>=HubGuide.ALL.size()) return;
        page=HubGuide.ALL.get(i);
        opened=Util.getMillis();
    }
    @Override public boolean mouseClicked(double x,double y,int button) {
        int hit=hit(x,y);
        if (button!=0 || hit<0) return super.mouseClicked(x,y,button);
        if (minecraft.player!=null) minecraft.player.playSound(SoundEvents.UI_BUTTON_CLICK.get(),.38f,1.18f);
        if (hit<11) select(hit);
        else if (hit==11) onClose();
        else action(hit==13).run.run();
        return true;
    }
    @Override public boolean keyPressed(int key,int scan,int mods) {
        if (key==GLFW.GLFW_KEY_UP || key==GLFW.GLFW_KEY_LEFT) select(page.ordinal()-1);
        else if (key==GLFW.GLFW_KEY_DOWN || key==GLFW.GLFW_KEY_RIGHT) select(page.ordinal()+1);
        else return super.keyPressed(key,scan,mods);
        return true;
    }
    @Override public boolean mouseScrolled(double x,double y,double delta) {
        select(page.ordinal()+(delta<0?1:-1));
        return true;
    }

    @Override public void render(GuiGraphics g,int mx,int my,float dt) {
        int hover=hit(mx,my), tint=tint();
        var state=progress();
        boolean done=state!=null && state.done(page);
        boolean demo=state!=null && state.demo();
        int total=HubGuide.ALL.size()-(demo?1:0);
        int count=state==null?0:state.count()-(demo && state.done(HubGuide.REPAIR)?1:0);
        g.fill(0,0,width,height,0x91020a15);
        var pose=g.pose();
        pose.pushPose();
        pose.translate(left,top,0);
        pose.scale(scale,scale,1);
        g.fill(-1,-1,W+1,H+1,0xff2a4867);
        g.fill(0,0,W,H,0xff081322);
        g.fill(0,0,64,2,tint);
        g.fill(12,38,516,39,0xff243c55);
        label(g,"Бортовой терминал",15,20,187,1.42f,INK,false);
        label(g,state==null?"Справочник  /  без связи с проектом":
                (demo?"Демо":"Горизонт")+"    /    Личный прогресс   "+count+" из "+total,211,19,262,1,MUTED,true);
        if (state!=null) for(int i=0;i<total;i++) {
            int x=343-9*total+i*18;
            g.fill(x,29,x+16,31,i<count?MINT:0xff2c435d);
        }
        g.fill(493,8,517,32,hover==11?0xff345779:0xff172d46);
        label(g,"×",493,20,24,1.3f,INK,true);
        for (var entry:HubGuide.ALL) {
            int i=entry.ordinal(), y=45+i*22;
            boolean active=entry==page, checked=state!=null && state.done(entry);
            g.fill(12,y,159,y+20,active?0xff1a3857:hover==i?0xff162d49:0xff0f2036);
            if (active) g.fill(12,y,14,y+20,tint);
            label(g,(i<9?"0":"")+(i+1),17,y+11,15,.9f,active?tint:MUTED,true);
            label(g,entry.label,37,y+11,105,1,active?INK:0xffb5cbe4,false);
            if (demo && entry==HubGuide.REPAIR) g.fill(147,y+11,152,y+12,MUTED);
            else g.fill(147,y+9,152,y+14,checked?MINT:0xff354b65);
        }
        label(g,page.title,171,56,258,1.32f,INK,false);
        label(g,demo && page==HubGuide.REPAIR?"Не требуется":done?"Выполнено":page==HubGuide.BUILD && state!=null?state.stages()+" из 9":
                state==null?"Справка":"В работе",433,56,80,1,done?MINT:tint,true);
        art(g,Util.getMillis()-opened,state);
        paragraph(g,description(state),161,0xffc4d6eb);
        g.fill(170,208,516,260,0xff10243b);
        g.fill(170,208,172,260,done?MINT:tint);
        paragraph(g,page==HubGuide.REPAIR && (demo || done)?
                "Откройте раздел «Умбра». Состояние врат и количество собранных кристаллов можно проверить через /resonance.":page.objective,214,INK);
        for (int i=0;i<2;i++) {
            Action a=action(i==1);
            int x=i==0?170:342,w=i==0?166:174;
            if (a==null) {
                label(g,"Навигация доступна в хабе",x,279,w,.91f,MUTED,true);
                continue;
            }
            g.fill(x,267,x+w,292,hover==12+i?0xff2f5574:i==0?0xff16435a:0xff1a304a);
            label(g,a.label,x+5,279,w-10,1,i==0?ICE:INK,true);
        }
        pose.popPose();
    }

    private void art(GuiGraphics g,long ms,HubGuide.Progress state) {
        int x=170,y=71,w=346,h=82;
        float t=ms/1000f;
        if (page==HubGuide.ARRIVAL || page==HubGuide.PLANET || page==HubGuide.CARGO) {
            float flight=ms%5600/5600f;
            if (page==HubGuide.PLANET) ClientLogisticsMap.departure(g,x,y,w,h,ms,(int)(ms/5600%2),flight);
            else ClientLogisticsMap.draw(g,x,y,w,h,ms,flight,(flight+.45f)%1,-1);
            label(g,"NORMAL",179,81,73,.78f,ICE,true);
            label(g,"EXPERT",433,81,73,.78f,0xffffbf63,true);
        } else if (page==HubGuide.BUILD || page==HubGuide.LAUNCH || page==HubGuide.UMBRA || page==HubGuide.REPAIR) {
            boolean gate=page==HubGuide.UMBRA || page==HubGuide.REPAIR;
            int parts=state==null ? 0 : state.stages();
            int completion=page==HubGuide.BUILD ? parts*10000/9 : 10000;
            ClientHubReactorAtlas.scene(g,gate?HubReactorChain.GATE:HubReactorChain.REACTOR,
                    x,y,w,h,completion,completion,t,page==HubGuide.LAUNCH?1:0);
            if (page==HubGuide.BUILD && state!=null) {
                String tier=parts==9?"MAX":HubReactorPhase.ALL.get(parts).tier;
                label(g,"Смета  /  "+tier,187,103,91,1,ICE,true);
                for(int i=0;i<9;i++) g.fill(190+i*10,120,198+i*10,124,i<parts?MINT:0xff335575);
            }
        } else {
            ClientLogisticsAtlas.sky(g,x,y,w,h);
            int accent=tint(), cy=112+(int)(sin(t*2)*3);
            for (int i=0;i<92;i++) {
                double a=i*PI/46+t*.28;
                int px=343+(int)(cos(a)*99),py=112+(int)(sin(a)*21);
                int radius=i%23==0?2:1;
                g.fill(px-radius,py-radius,px+radius,py+radius,i%23==0?accent:0x606a9cc6);
            }
            var item=ClientHubReactorCatalog.icon(switch(page) {
                case ARCHIVE -> "cointcoregto:orbit_energy";
                case SMITH -> "cointcoregto:umbra_tuning_fork";
                default -> page.icon;
            });
            g.pose().pushPose();
            g.pose().translate(317,cy-26,0);
            g.pose().scale(3.25f,3.25f,1);
            g.renderItem(item,0,0);
            g.pose().popPose();
            label(g,switch(page) {
                case ARCHIVE -> "HELIOS";
                case SMITH -> "УМБРА";
                default -> "LuV";
            },178,111,58,1,accent,true);
        }
    }
}
