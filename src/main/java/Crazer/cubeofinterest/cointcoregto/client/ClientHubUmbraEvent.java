package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubUmbraEvent;
import Crazer.cubeofinterest.cointcoregto.HubUmbraEvent.View;
import Crazer.cubeofinterest.cointcoregto.HubResonanceNetwork.Beat;
import Crazer.cubeofinterest.cointcoregto.UmbraTransit;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.Level;

import static Crazer.cubeofinterest.cointcoregto.HubUmbraEvent.Kind.*;

public final class ClientHubUmbraEvent {
    private static View state;
    private static long synced;
    private static Connection origin;
    static BlockPos destination;
    private ClientHubUmbraEvent(){}
    public static void receive(View value,BlockPos to) {
        long now=Util.getMillis();
        var p=Minecraft.getInstance().player;
        if(p!=null && value.kind()==HEART && value.age()>=HubUmbraEvent.BREAK
                && (state==null || state.kind()!=HEART || state.age()<HubUmbraEvent.BREAK)) {
            p.playSound(value.progress()>=1000?SoundEvents.AMETHYST_BLOCK_BREAK:SoundEvents.BEACON_DEACTIVATE,1,.65f);
            if(value.progress()>=1000)p.playSound(SoundEvents.BEACON_ACTIVATE,.95f,.6f);
        }
        state=value;
        synced=now;
        destination=to;
        origin=ClientHub.connection();
    }
    static void clear(){ origin=null; state=null; destination=null; }
    static View current(long now) {
        var level=Minecraft.getInstance().level;
        if(level==null || state==null || origin==null || origin!=ClientHub.connection())return null;
        if(state.kind()==TRANSFER)return level.dimension()==Level.OVERWORLD && now-synced<6000?state:null;
        return level.dimension()==UmbraTransit.UMBRA && now-synced<2200?state:null;
    }
    static int age(long now){return state==null?0:state.age()+(int)(now-synced);}
    static boolean heart(long now) {
        var v=current(now);
        return v!=null && v.kind()==HEART && age(now)>=0;
    }
    static float dim(long now) {
        var v=current(now);
        if(v==null || age(now)<0)return 0;
        float age=age(now);
        return switch(v.kind()) {
            case ECLIPSE -> net.minecraft.util.Mth.clamp(Math.min(age,45000-age)/2200f,0f,1f);
            case EVAC -> net.minecraft.util.Mth.clamp(age/60000f,0f,1f)*.76f;
            case COLLAPSE -> v.progress()>=1000?0:.32f;
            default -> 0;
        };
    }
    static boolean other(BlockPos target,long now) {
        var v=current(now);
        return v!=null && v.kind()==GOLD && age(now)>=0 && (target.equals(Beat.VEINS.get(0)) || v.progress()==1000);
    }
    static String waiting(long now) {
        var v=current(now);
        if(v==null)return null;
        int age=age(now);
        if(v.kind()!=HEART || age<=-9000)return null;
        if(age>=HubUmbraEvent.BREAK)return v.progress()>=1000?"Оболочка расколота":"Сердце уходит в Шов";
        if(age<HubUmbraEvent.INTRO)return "Смотри на север  ·  Бьём с любого места";
        return "Приготовься к следующей серии";
    }
    static String dropsHint(View v) {
        if(!v.canCollect()) return v.bank()>0?"Заверши серию  ·  +"+v.bank()+" к добыче":"Все осколки собраны  ·  Возвращайся к жилам";
        return (v.kind()==STORM?"Прыгай к осколкам над мостом":"Лови осколки на мосту")
                +"  ·  "+v.collected()+" / "+HubUmbraEvent.MAX_DROPS;
    }

    private static String warning(HubUmbraEvent.Kind kind) {
        return switch(kind) {
            case STORM,RAIN -> "Иди на мост за осколками";
            case HEART -> "Держи кирку в руке  ·  Восемь общих серий";
            case COLLAPSE -> "Удерживай Shift, чтобы устоять";
            case GOLD -> "Иди к золотой жиле в центре острова";
            case ECLIPSE -> "Попади пять раз для бонуса";
            default -> "Обнаружена аномалия Шва";
        };
    }
    private static void line(GuiGraphics g,String value,int x,int y,int width,int tint,boolean title) {
        var font=Minecraft.getInstance().font;
        var msg=Component.literal(value).withStyle(title?ClientHubTabFonts.heading():ClientHubTabFonts.body());
        float scale=Math.min(1f,(float)width/Math.max(1,font.width(msg)));
        var pose=g.pose();pose.pushPose();
        pose.translate(x,y+(1-scale)*4,0);pose.scale(scale,scale,1);
        g.drawString(font,msg,0,0,tint,false);
        pose.popPose();
    }
    static void hud(GuiGraphics g,long now) {
        var state=current(now);
        if(state==null || state.kind()==TRANSFER || state.kind()==NONE && state.bank()==0)return;
        var k=state.kind();
        int t=age(now);
        boolean warn=t<0, full=state.progress()>=1000;
        int accent=full && !warn?0xff75f5ce:switch(k) {
            case COLLAPSE,EVAC -> 0xffff9779;
            case GOLD -> 0xffffd477;
            case STORM,RAIN -> 0xff74f1ff;
            default -> 0xffd0afff;
        };
        int w=g.guiWidth(),h=g.guiHeight();
        var pose=g.pose();
        pose.pushPose();
        pose.translate(0,0,455);
        if(k==EVAC && t>51000){
            float f=Math.min(1,(t-51000)/9000f);
            int edge=Math.round(f*h*.045f);
            g.fill(0,0,w,edge,0xf0020711);g.fill(0,h-edge,w,h,0xf0020711);
            g.fillGradient(0,edge,w,h/4,(int)(130*f)<<24|0x8c60fa,0);
            g.fillGradient(0,h-h/4,w,h-edge,0,(int)(142*f)<<24|0x69f5ff);
            if(t>58800)g.fill(0,0,w,h,(int)(178*Math.min(1,(t-58800)/1200f))<<24|0xc3eeff);
        }
        float scale=Math.min(1f,Math.min(w/602f,h/324f));
        pose.translate(w*.5f-124*scale,Math.min(22,h*.06f),0);
        pose.scale(scale,scale,1);
        ClientHubReactor.box(g,0,0,248,37,0xe0061022);
        g.fill(0,2,2,34,accent);
        g.fillGradient(2,2,246,35,0x17000000 | (accent&0xffffff),0x00000000);
        g.fill(181,4,243,16,0xba06101f);
        String head=k==NONE?"Осколки Шва":k.title;
        String right=warn?"Через "+((-t+999)/1000)+" с":k==NONE?"+"+state.bank():Math.max(0,(k.duration-t+999)/1000)+" с";
        String sub=warn?warning(k):switch(k){
            case STORM,RAIN -> dropsHint(state);
            case GOLD -> full?"Все жилы дают двойную добычу":"Золотая жила  ·  ×2  ·  "+(state.progress()/10)+"%";
            case COLLAPSE -> full?"Шов стабилизирован":"Заверши серии для стабилизации  ·  "+state.progress()/10+"%";
            case ECLIPSE -> "Пять попаданий  ·  +1 кристалл";
            case HEART -> t>=HubUmbraEvent.BREAK?(full?"Сердце расколото":"Оболочка устояла"):
                    (full?"Раскол  ·  +1 за серию":"Раскол  "+state.progress()/10+"%")+"  /  Серия "+net.minecraft.util.Mth.clamp(1+(t-HubUmbraEvent.INTRO)/HubUmbraEvent.PHRASE_MS,1,HubUmbraEvent.PHRASES)+" из "+HubUmbraEvent.PHRASES;
            case EVAC -> "К южной арке  ·  /umbra return";
            default -> "Заверши серию для зачёта";
        };
        line(g,head,9,6,171,accent,true);
        int timeWidth=Minecraft.getInstance().font.width(Component.literal(right).withStyle(ClientHubTabFonts.body()));
        line(g,right,239-Math.min(timeWidth,54),6,54,accent,false);
        line(g,sub,9,19,232,0xffe6f4ff,false);
        int amount=warn?1000+t*1000/HubUmbraEvent.WARNING:switch(k){
            case GOLD,COLLAPSE,HEART -> state.progress();
            case NONE -> state.bank()*1000/HubUmbraEvent.MAX_DROPS;
            default -> 1000-t*1000/k.duration;
        };
        g.fill(9,32,239,34,0xff244058);
        int end=9+net.minecraft.util.Mth.clamp(amount,0,1000)*230/1000;
        if(end>9) {
            g.fill(9,32,end,34,accent);
            g.fill(end-1,31,end,35,0xfff0fcff);
        }
        pose.popPose();
    }
}
