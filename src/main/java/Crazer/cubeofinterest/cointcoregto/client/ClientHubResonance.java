package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubResonanceNetwork.State;
import Crazer.cubeofinterest.cointcoregto.UmbraTransit;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import static Crazer.cubeofinterest.cointcoregto.industry.ParallaxMachine.*;

/** A projection of the lobby clock. Crossing and crystal collection are decided by the server. */
@Mod.EventBusSubscriber(modid="cointcoregto", value=Dist.CLIENT)
public final class ClientHubResonance {
    private static final ResourceLocation ICON = ResourceLocation.fromNamespaceAndPath("cointcoregto","textures/item/umbra_crystal.png");
    private static final int CYAN=0xff87ecff, LILAC=0xffc7afff, MUTED=0xff9cb2d0, TEXT=0xffedf5ff, GOLD=0xffffc875;
    private static Connection origin;
    private static Connection repairSource;
    private static int points=-1;
    private static String[] engineers={}, teams={};
    public static void repair(Connection connection,int score,String players,String groups) {
        if (connection==null || connection!=ClientHub.connection()) return;
        repairSource=connection;
        points=score;
        engineers=players.split("\n",3);
        teams=groups.split("\n",3);
    }
    private static State state;
    private static long received, opened, closed, pulse;
    private static float from;
    private static long changed;

    private ClientHubResonance() {}

    public static void receive(State s) {
        long now=Util.getMillis();
        State old=current(now);
        if (old==null || !java.util.Objects.equals(old.center(),s.center()) || old.facing()!=s.facing()) {
            opened=closed=pulse=0;
            old=null;
        }
        // Keep the 12-second idle loop continuous across snapshots. Joiners see the open gate immediately.
        if (s.open() && (old==null || !old.open())) opened=now;
        if (!s.open() && old!=null && old.open()) closed=Math.min(now,received+old.remainingMs());
        if (old==null || !s.phase().equals(old.phase()) || s.goal()!=old.goal() || s.total()<old.total()) {
            from=s.total();
            changed=now;
        } else if (s.total()>old.total()) {
            from=amount(now);
            changed=pulse=now;
        }
        state=s;
        received=now;
        origin=ClientHub.connection();
    }

    private static float amount(long now) {
        float t=Math.min(1,(now-changed)/550f);
        return from+(state.total()-from)*t*(2-t);
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        if (event.getConnection()==null || event.getConnection()==repairSource) {
            repairSource=null;
            points=-1;
            engineers=teams=new String[0];
        }
        if (event.getConnection()==null || event.getConnection()==origin) {
            state=null;
            origin=null;
        }
    }

    static State current(long now) {
        return state!=null && origin!=null && origin==ClientHub.connection() && origin.isConnected()
                && now-received<10_000 ? state : null;
    }

    private static long remaining(long now) { return Math.max(0,state.remainingMs()-(now-received)); }
    static float pulse(long now) { return pulse==0 ? 0 : Math.max(0,1-(now-pulse)/1250f); }
    static float charge(long now) {
        return state.charging() && !state.open() ? Math.max(0,1-remaining(now)/300_000f) : 0;
    }

    static float gateAge(long now,int loopMillis) {
        if (state.open()) {
            if (remaining(now)>0) return OPENING+(now-opened)%loopMillis/50f;
            return OPENING+HOLD+(now-received-state.remainingMs())/50f;
        }
        if (closed!=0 && now-closed<CLOSING*50L) return OPENING+HOLD+(now-closed)/50f;
        return state.charging() ? Math.max(-1,OPENING-remaining(now)/50f) : -1;
    }

    @SubscribeEvent public static void overlay(RenderGuiEvent.Post event) {
        var mc=Minecraft.getInstance();
        if (mc.level==null || mc.player==null || mc.screen!=null || mc.options.hideGui ||
                mc.options.keyPlayerList.isDown() || mc.options.renderDebug) return;
        long now=Util.getMillis();
        var s=current(now);
        if (s==null || s.center()==null) return;
        boolean inside=mc.level.dimension()==UmbraTransit.UMBRA;
        boolean repair=!inside && !s.charging() && !s.open() && repairSource==origin && points>=0
                && s.center().distToCenterSqr(mc.player.position())<24*24;
        if (!inside && (mc.level.dimension()!=Level.OVERWORLD || !repair && !s.charging() && !s.open()
                || s.center().distToCenterSqr(mc.player.position())>48*48)) return;

        var g=event.getGuiGraphics();
        var pose=g.pose();
        // Keep the crosshair, map, TAB and hotbar clear at the largest GUI scale.
        if (inside && s.open()) ClientHubRhythm.render(g,now);
        int width=184, height=repair ? 149 : inside ? 104 : 40;
        float scale=Math.min(1f,Math.min((g.guiWidth()/2f-22)/width,(g.guiHeight()-82f)/height));
        if (scale<=0) return;
        pose.pushPose();
        try {
            float y=(g.guiHeight()-height*scale)*.5f;
            if (inside && s.open() && ClientHubRhythm.current()!=null) {
                boolean survival=mc.gameMode!=null && mc.gameMode.canHurtPlayer();
                float top=ClientHubRhythm.bottom(g.guiHeight(),survival)
                        -45*ClientHubRhythm.scale(g.guiWidth(),g.guiHeight(),survival);
                y=Math.min(y,top-height*scale-5);
            }
            pose.translate(6, Math.max(5,Math.round(y)), 0);
            pose.scale(scale,scale,1);
            ClientHubReactor.box(g,0,0,width,height,0xdc071226);
            g.fillGradient(0,3,2,height-3,LILAC,CYAN);
            g.fill(7,21,width-7,22,0xff293c55);
            g.blit(ICON,6,3,0,0,15,15,15,15);
            if (repair) {
                row(g,mc.font,23,7,width-8,"Параллакс",TEXT,points+" / 10 000",CYAN,true);
                g.fill(8,25,width-8,28,0xff293c55);
                if(points>0)g.fill(8,25,8+Math.min(points,10000)*(width-16)/10000,28,LILAC);
                for(int i=0;i<2;i++) {
                    int top=34+i*49;
                    row(g,mc.font,8,top,width-8,i==0?"Инженеры":"Команды",LILAC,"",TEXT,true);
                    var lines=i==0?engineers:teams;
                    for(int j=0;j<3;j++) {
                        String line=j<lines.length?lines[j]:"";
                        int split=line.lastIndexOf(" · ");
                        row(g,mc.font,8,top+12+j*11,width-8,(j+1)+"   "+(split<0?"—":line.substring(0,split)),
                                j==0?GOLD:TEXT,split<0?"":line.substring(split+3),CYAN,false);
                    }
                }
                row(g,mc.font,8,134,width-8,points<10000?"Сдать детали у Игоря · от HV":"Врата восстановлены",CYAN,"",TEXT,false);
                return;
            }
            int seconds=(int)((remaining(now)+999)/1000);
            String timer=seconds/60+":"+(seconds%60<10?"0":"")+seconds%60;
            row(g,mc.font,23,7,width-8,"Резонанс Умбры",TEXT,timer,
                    seconds<=60?GOLD:CYAN,true);
            if (!inside) {
                row(g,mc.font,8,27,width-8,s.open()?"Проход открыт":"Врата заряжаются",CYAN,
                        s.open()?"До закрытия":"До открытия",MUTED,false);
                return;
            }

            String factor="×"+s.factor()/10+(s.factor()%10==0?"":","+s.factor()%10);
            String next=s.next()>s.active() ? "ещё "+(s.next()-s.active())+" до бонуса" : "максимум";
            row(g,mc.font,8,27,width-8,"Активны  "+s.active()+"  ·  "+next,LILAC,factor,CYAN,true);
            row(g,mc.font,8,40,width-8,s.phase(),MUTED,s.total()+" / "+s.goal(),TEXT,false);
            int fill=s.goal()<=0 ? 0 : Math.round((width-16)*Math.min(1,amount(now)/s.goal()));
            g.fill(8,51,width-8,54,0xff293c55);
            if (fill>0) {
                g.fillGradient(8,51,8+fill,54,LILAC,0xff895de1);
                g.fill(7+fill,51,8+fill,54,CYAN);
            }
            var beat=ClientHubRhythm.current();
            String action=s.goal()>0 && s.total()>=s.goal() ? "Цель достигнута" : !s.open() ? "Проход закрыт"
                    : beat==null?"Загрузка…":beat.tool().forged()?"Личная кирка":"Учебная кирка";
            row(g,mc.font,8,60,width-8,"Мой вклад  "+s.personal(),TEXT,action,CYAN,false);
            if (beat!=null) {
                var tool=beat.tool();
                g.fill(7,72,width-7,73,0xff293c55);
                if (tool.forged()) {
                    row(g,mc.font,8,77,width-8,"Камертон · Ур. "+tool.level(),GOLD,"+"+tool.bonus()+"%",GOLD,true);
                    row(g,mc.font,8,90,width-8,"Опыт  "+tool.xp(),TEXT,tool.nextXp()<0?"Максимум":"Далее  "+tool.nextXp(),CYAN,false);
                } else {
                    row(g,mc.font,8,77,width-8,"Осколки  "+tool.shards()+" / "+Crazer.cubeofinterest.cointcoregto.HubResonanceRhythm.COST,LILAC,"Опыт  "+tool.xp(),TEXT,false);
                    row(g,mc.font,8,90,width-8,tool.canForge()?"Пора в кузницу":"Кузница в хабе",GOLD,tool.canForge()?"/umbra return":"Камертон",CYAN,false);
                }
            }
        } finally { pose.popPose(); }
    }

    private static void row(GuiGraphics g,Font font,int x,int y,int end,String left,int tint,
                            String right,int accent,boolean title) {
        var style=title ? ClientHubTabFonts.heading() : ClientHubTabFonts.body();
        var value=Component.literal(right).withStyle(style);
        int rightX=end-font.width(value);
        g.drawString(font,value,rightX,y,accent,false);
        var label=Component.literal(left).withStyle(style);
        if (font.width(label)>rightX-x-5) {
            var ellipsis=Component.literal("…").withStyle(style);
            var head=font.substrByWidth(label,Math.max(0,rightX-x-5-font.width(ellipsis)));
            label=Component.literal(head.getString()).withStyle(style).append(ellipsis);
        }
        g.drawString(font,label,x,y,tint,false);
    }
}
