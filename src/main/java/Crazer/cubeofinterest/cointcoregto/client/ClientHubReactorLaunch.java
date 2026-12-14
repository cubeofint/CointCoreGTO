package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorChain;
import Crazer.cubeofinterest.cointcoregto.HubReactorLaunch;
import Crazer.cubeofinterest.cointcoregto.HubReactorNetwork.Broadcast;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import static Crazer.cubeofinterest.cointcoregto.HubReactorLaunch.DURATION;
import static java.lang.Math.*;

/** The camera and particles are functions of elapsed time. Joining mid-show requires no simulation catch-up. */
final class ClientHubReactorLaunch {
    private static final int CYAN = 0xff54e5ff, AMBER = 0xffffb85d, ICE = 0xffe6f6ff, MUTED = 0xff93adce;
    private static final int[] MARKS = {0, 4_000, 8_000, 13_000, 18_000, DURATION};
    private static final String[] PHASES = {"Питание контуров","Разгон колец","Накопление энергии",
            "Ядро запущено","Орбитальные врата"};
    private final String credit;
    private long start, localStart;
    private boolean watching, replay;
    private int sounded;

    ClientHubReactorLaunch(Broadcast packet) {
        credit = HubReactorLaunch.credit(packet.player(),packet.side());
        start = Util.getMillis() - packet.position();
    }

    void sync(int offset) {
        // Ignore small fluctuations in transit time and never rewind an animation already underway.
        long now = Util.getMillis();
        if (now-start < DURATION && (offset > now-start+100 || now < start && offset < now-start-250))
            start = now-offset;
    }

    int position() { return (int)min(DURATION,Util.getMillis()-start); }
    boolean live() { return position() < DURATION; }
    String action() { return live() ? "Смотреть запуск" : "Повтор запуска"; }
    String status() { return HubReactorLaunch.status(position()); }
    String caption() { return live() ? status() + " · " + credit : credit; }
    boolean watching() { return watching; }
    void leave() { watching = false; }

    void watch() {
        watching = true;
        if (!live()) replay();
        else {
            replay = false;
            sounded = phase(position());
        }
    }

    void replay() {
        localStart = Util.getMillis();
        replay = true;
        sounded = -1;
    }

    private int elapsed() { return replay ? (int)min(DURATION,Util.getMillis()-localStart) : position(); }
    boolean finished() { return elapsed() >= DURATION; }

    private static int phase(int ms) {
        int n = -1;
        while (n+1 < MARKS.length && ms >= MARKS[n+1]) n++;
        return n;
    }

    void tick() {
        int n = phase(elapsed());
        if (n <= sounded) return;
        sounded = n;
        if (n >= PHASES.length) return;
        var sound = switch (n) {
            case 0 -> SoundEvents.BEACON_ACTIVATE;
            case 3 -> SoundEvents.BEACON_POWER_SELECT;
            default -> SoundEvents.AMETHYST_BLOCK_CHIME;
        };
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound,.72f+.12f*n,.35f));
    }

    private static void center(GuiGraphics g, Font font, String text, int x, int y, int tint, int width, float scale) {
        var label = Component.literal(text).withStyle(scale > 1 ? ClientHubTabFonts.heading() : ClientHubTabFonts.body());
        int pixels = max(1,font.width(label));
        scale = min(scale,width/(float)pixels);
        var pose = g.pose();
        pose.pushPose();
        pose.translate(x-scale*pixels/2,y-4*scale,0);
        pose.scale(scale,scale,1);
        g.drawString(font,label,0,0,tint,false);
        pose.popPose();
    }

    void render(GuiGraphics g, Font font, int width, int height) {
        int ms = elapsed(), n = min(PHASES.length-1,phase(ms));
        boolean compact = height < 300;
        int x = width/2, y = height/2, size = min(height-(compact?106:124), (int)(width*.72f));
        float t = max(0,ms/1000f);
        float clock = (ms < 0 ? (HubReactorLaunch.COUNTDOWN + ms) : ms+HubReactorLaunch.COUNTDOWN)/1000f;
        g.fillGradient(0,0,width,height,0xff030918,0xff0a1932);
        space(g,x,y,size,clock,t);
        int color = n == 4 ? 0xff8abfff : n == 3 ? 0xff7cffe1 : CYAN;
        String mode = replay ? "ПОВТОР" : n == -1 ? "ДО ЗАПУСКА" : "В ЭФИРЕ";
        if (ms == DURATION) mode = "СЛЕДУЮЩИЙ ПРОЕКТ";
        center(g,font,mode,x,compact?14:19,color,width-90,1);
        center(g,font,n < 0 ? "Реактор   " + HubReactorLaunch.timer(ms) : PHASES[n],
                x,compact?33:43,ICE,width-56,compact?1.52f:2.1f);
        if (!compact) center(g,font,credit,x,63,MUTED,width-32,1);

        if (ms == DURATION) return;
        int base = height-(compact?18:26), span = min(width-46,450);
        if (n < 0) {
            center(g,font,compact?credit:"Normal и Expert собрали все материалы",x,base-14,ICE,span,1);
            center(g,font,"Вернуться к трансляции   /project watch",x,base+1,MUTED,span,1);
        } else {
            String hint = switch (n) {
                case 0 -> "Normal и Expert подают энергию в ядро";
                case 1 -> "Три магнитных кольца выходят на рабочую скорость";
                case 2 -> "Заряд ядра    " + (ms-8000)/50 + "%";
                case 3 -> "Энергия поступает на орбиту";
                default -> "Этап 02   /   Путь к орбитальной станции";
            };
            center(g,font,hint,x,base-13,ICE,span,1);
            for (int i=0;i<PHASES.length;i++) {
                int l=x-span/2+span*MARKS[i]/DURATION, r=x-span/2+span*MARKS[i+1]/DURATION-3;
                g.fill(l,base,r,base+3,0xff234063);
                if (i<=n) g.fill(l,base,i<n?r:l+(r-l)*(ms-MARKS[i])/(MARKS[i+1]-MARKS[i]),base+3,color);
            }
        }
    }

    private static float smooth(float f) {
        f = max(0,min(1,f));
        return f*f*(3-2*f);
    }

    private static int alpha(int color,float k) {
        return (min(255,max(0,(int)(255*k)))<<24) | (color&0xffffff);
    }

    private static void space(GuiGraphics g, int x, int y, int size, float clock, float t) {
        g.flush();
        var art = new ClientHubReactorAtlas(g,CYAN,t,false);
        float turn = smooth((t-16)/2.6f), charge = smooth((t-7)/6), flare = smooth((t-12.4f)/.7f)*(1-smooth((t-13.1f)/1.6f));
        int mid = y+(int)(size*.03f);
        art.glow(x,mid,size*1.52f,size*.92f,0x6526569b);
        for (int i=1;i<=240;i++) {
            float px = ((i*271+i*i*41)%997)/997f*(x*2), py = ((i*193+i*i*17)%991)/991f*(y*2);
            float light = .44f+.25f*(float)sin(clock*.9f+i);
            art.rect(px,py,1,1,alpha(ICE,light));
            if (i%18==0) {
                art.rect(px-1.6f,py,4,.65f,alpha(CYAN,light));
                art.rect(px,py-1.6f,.65f,4,alpha(ICE,light));
            }
        }
        for (int dir=-1;dir<=1;dir+=2) {
            int tint = dir<0 ? CYAN : AMBER;
            float k = 1-turn;
            art.glow(x+dir*size*.48f,mid,size*.58f,size*.46f,alpha(tint,k*(.17f+charge*.19f)));
            art.ring(x,mid,size*.93f,size*.22f,.7f,dir*.15f,alpha(tint,.16f*k),0,1);
            for (int i=0;i<86;i++) {
                float u = (float)((i*.618034+clock*.12+t*t*.023)%1);
                float r = (1-u)*size;
                float px=x+dir*(r+size*.09f);
                float py=mid+(.08f*size+r*.23f)*(float)sin(i+clock*.98f+t*t*.034f);
                float opacity=(1-smooth((t-13)/2))*smooth(u*4)*(.16f+.84f*smooth(t/6));
                art.rect(px,py,.9f+charge*2,1,alpha(tint,opacity));
                if (i%3==0) art.glow(px,py,5,4,alpha(tint,.45f*opacity));
            }
        }
        if (t>13 && t<17) {
            float f = smooth((t-13)/4);
            art.ring(x,mid,size*(.3f+f*1.1f),size*(.15f+f*.7f),1.5f,0,alpha(ICE,(1-f)*.72f),0,1);
            art.glow(x,mid,10+size*f*.34f,size*1.5f,alpha(CYAN,1-f));
        }
        g.flush();
        if (turn < 1) {
            int energy = (int)(10000*smooth(t/4));
            ClientHubReactorModel.draw(g,x,mid,(int)(size*(.94f+.09f*charge)*(1-turn)),
                    energy,energy,clock,t);
        }
        if (turn > 0) {
            var sky = new ClientHubReactorAtlas(g,CYAN,t,false);
            sky.glow(x,mid,size*turn,size*.61f*turn,alpha(0xff469bfe,.62f*turn));
            g.flush();
            int preview = (int)(10000*smooth((t-18)/4));
            ClientHubReactorAtlas.model(g,HubReactorChain.GATE,x,mid,(int)(size*turn),preview,preview,t,-1);
        }
        if (flare > 0 || (turn > 0 && turn < 1)) {
            var light = new ClientHubReactorAtlas(g,CYAN,t,false);
            float power = flare+turn*(1-turn)*3.1f;
            light.glow(x,mid,size,size*.78f,alpha(0xff83edff,power*.76f));
            light.glow(x,mid,size*1.6f,size*.078f,alpha(ICE,power));
            light.glow(x,mid,size*.18f,size*.48f,alpha(ICE,power));
            g.flush();
        }
    }
}
