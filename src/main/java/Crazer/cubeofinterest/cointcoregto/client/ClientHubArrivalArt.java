package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubStationSystems;

import static java.lang.Math.*;
import static Crazer.cubeofinterest.cointcoregto.client.ClientHubTransitMesh.ease;

/** Coordinates in the centre of the shuttle windshield. The sealed airlock hides the handoff to the world. */
final class ClientHubArrivalArt implements ClientHubPanel {
    static final int DOCK=12600, SEALED=13700, OPEN=15300, FINISH=17200;
    private static final int WHITE=0xffeefaff, ICE=0xff66e9ff, GOLD=0xffffb95b, GREEN=0xff78f2bd,
            MUTED=0xff96acc6, VOID=0xff060b15, FRAME=0xff162537, EDGE=0xff425975;
    private final ClientHubSilhouette hull;
    private final String name;
    private final int stage;
    private final long ms;
    private final float w,h;
    private final boolean hot;
    private ClientHubHorizonArt.Canvas c;

    ClientHubArrivalArt(ClientHubSilhouette hull,String name,int stage,long ms,float halfW,float halfH,boolean hover) {
        this.hull=hull; this.name=name; this.stage=stage; this.ms=ms; this.w=halfW; this.h=halfH; hot=hover;
    }

    static float door(long ms) {
        return (float)(ease((ms-DOCK)/(double)(SEALED-DOCK))-ease((ms-OPEN)/(double)(FINISH-OPEN)));
    }

    static boolean skip(float x,float y,float halfH) {
        return x>=165 && x<=275 && y>=halfH-26 && y<halfH-4;
    }

    static float distance(long ms) {
        double f=max(0,1-ms/13900d);
        return (float)(129+f*f*540);
    }

    static String status(int stage) {
        return stage==0?"Аварийный резерв   "+HubStationSystems.RESERVE_PERCENT+"%":
                stage==9?"Реактор в сети":"Аврора   /   "+stage+" из 9";
    }

    private void rect(float x,float y,float dx,float dy,int color) {
        c.quad(x,y,x,y+dy,x+dx,y+dy,x+dx,y,color);
    }

    private void line(float x,float y,float a,float b,float width,int color) {
        float s=width*.5f/(float)max(.001,hypot(a-x,b-y)),u=(y-b)*s,v=(a-x)*s;
        c.quad(x-u,y-v,x+u,y+v,a+u,b+v,a-u,b-v,color);
    }

    private void marker(float x,float y,float radius,int color) {
        for (int i:new int[]{-1,1}) for (int j:new int[]{-1,1}) {
            float a=x+i*radius,b=y+j*radius;
            line(a,b,a-i*6,b,1.1f,color);
            line(a,b,a,b-j*6,1.1f,color);
        }
    }

    @Override public void glass(ClientHubHorizonArt.Canvas canvas) {
        c=canvas;
        float slide=door(ms);
        if (ms<SEALED) {
            float f=(float)ease(ms/12400d);
            float range=distance(ms);
            float x=(1-f)*42,y=-10-14*(1-f);
            hull.draw(canvas,x,y,52700/range,range,.61*(1-f),.49*(1-f)+.025,stage,1,false,0);
            for (int i=0;i<30;i++) {
                float v=(ms*.00009f+i*.173f)%1;
                float px=(float)(sin(i*17.1)*(36+v*v*360)),py=(float)(cos(i*17.1)*(32+v*v*165));
                line(px,py,px*1.012f,py*1.012f,.75f,0x9482b9cb);
            }
            marker(0,-10,17+12*(1-f),0xc960e5f4);
            line(-7,-10,7,-10,.6f,0xc0adfaff);
            line(0,-17,0,-3,.6f,0xc0adfaff);
            cockpit();
        }
        if (slide>0) doors(slide);
        if (ms<OPEN) {
            // Fixed header and flight instruments do not depend on the brightness of the skybox.
            rect(-w,-h,2*w,31,VOID);
            rect(-w,-h+31,2*w,1,EDGE);
            rect(-272,-h+11,3,11,ICE);
            rect(-w,h-31,2*w,31,VOID);
            rect(-w,h-32,2*w,1,EDGE);
            rect(165,h-26,110,22,hot?0xff285478:FRAME);
            for (int i=0;i<4;i++) rect(-271+i*65,h-10,61,1.4f,EDGE);
            float p=4*min(1,ms/(float)OPEN);
            for (int i=0;i<4;i++) rect(-271+i*65,h-10,61*min(1,max(0,p-i)),1.4f,ICE);
        }
    }

    private void cockpit() {
        for (int s:new int[]{-1,1}) {
            // Side posts, dual gasket, radial stiffeners and a bank of recessed running lights.
            float dx=s*274;
            c.quad(s*w,-h,dx,-h,s*217,-100,s*w,-100,FRAME);
            c.quad(s*w,-100,s*217,-100,s*258,-49,s*w,-49,FRAME);
            c.quad(s*w,-49,s*258,-49,s*241,69,s*w,69,FRAME);
            c.quad(s*w,69,s*241,69,s*178,111,s*w,111,FRAME);
            c.quad(s*w,111,s*178,111,s*166,h,s*w,h,FRAME);
            for (int i=0;i<3;i++) {
                int col=i==0?VOID:i==1?EDGE:0xff243950;
                float d=9*i;
                line(s*(216+d),-101,s*(258+d),-49,i==0?14:7,col);
                line(s*(258+d),-49,s*(241+d),69,i==0?14:7,col);
                line(s*(241+d),69,s*(178+d),112,i==0?14:7,col);
            }
            line(s*253,-45,s*238,55,1.1f,0xff679ab0);
            for (int i=0;i<8;i++) {
                float x=(272-i*1.5f)*s;
                line(x,-31+i*11,x-s,-24+i*11,3,i==5?GOLD:i<=2?ICE:EDGE);
            }
            for (int i=0;i<6;i++) line(s*(105+14*i),-h+37,s*(112+14*i),-h+43,2,EDGE);
            for (int i=-4;i<=4;i++) {
                int y=-14+i*10;
                line(s*208,y,s*(208+(i==0?14:i%2==0?9:5)),y,1,i==0?ICE:0x9b699ab9);
            }
        }
        c.quad(-w,-h,-214,-100,214,-100,w,-h,FRAME);
        c.quad(-216,-100,-183,-108,183,-108,216,-100,VOID);
        rect(-174,-107,348,2,EDGE);
        rect(-101,-106,202,1,ICE);
        rect(-w,103,2*w,h-103,FRAME);
        c.quad(-w,103,-176,87,176,87,w,103,VOID);
        c.quad(-192,h,-167,88,167,88,192,h,0xff0a1525);
        rect(-161,89,322,1,ICE);
        for (int s:new int[]{-1,1}) {
            float x=s<0?-271:199;
            rect(x,109,72,29,VOID);
            rect(x+3,112,66,2,EDGE);
            for (int j=0;j<12;j++) {
                float level=(float)(4+11*abs(cos(j*.2+ms*.0014)));
                rect(x+7+j*5,134-level,3,level,j<9?0xff347d98:s<0?ICE:GOLD);
            }
        }
    }

    private void doors(float f) {
        for (int s:new int[]{-1,1}) {
            float x=s*w*(1-f);
            rect(s<0?x-w:x,-h,w+1,2*h,0xff101c2b);
            for (int j=-3;j<=3;j++) {
                float y=j*50;
                line(x+s*14,y,x+s*w,y,2,VOID);
                line(x+s*15,y+2,x+s*w,y+2,1,0xff364254);
                for (int k=0;k<4;k++) line(x+s*(52+9*k),y+9,x+s*(56+9*k),y+16,3,EDGE);
            }
            line(x+s*3,-h,x+s*3,h,6,VOID);
            line(x+s*9,-h,x+s*9,h,2,ms<14800?GOLD:GREEN);
            for (int k=-1;k<=1;k++) {
                float y=k*86;
                line(x+s*21,y-20,x+s*21,y+20,7,EDGE);
                line(x+s*21,y-13,x+s*21,y+13,3,VOID);
            }
        }
        if (f>.999) {
            rect(-134,-30,268,60,VOID);
            rect(-134,-30,268,1,ms<14800?GOLD:GREEN);
        }
    }

    private void center(String s,int y,int width,float size,int color) {
        c.label(s,-width/2,y,width,size,color,true,1);
    }

    @Override public void ink(ClientHubHorizonArt.Canvas canvas) {
        c=canvas;
        if (ms>=OPEN) return;
        c.label("GREGTECH   /   ТРАНСПОРТ", -262,11-(int)h,195,1.05f,WHITE,true,0);
        c.label(status(stage),65,11-(int)h,205,1.08f,stage==0?GOLD:ICE,true,2);
        String step=ms<4200?"Сближение":ms<8600?"Заход на стыковку":ms<DOCK?"Захват шлюза":"Стыковка";
        c.label(step,-271,(int)h-25,210,1.02f,MUTED,false,0);
        c.label("Пропустить   Esc",165,(int)h-20,110,.97f,WHITE,true,1);
        if (ms>=SEALED) {
            center(ms<14800?"Стыковка завершена":"Шлюз открыт",-13,248,1.45f,ms<14800?GOLD:GREEN);
            center("Станция «Горизонт»",7,248,1.06f,MUTED);
        } else if (ms<DOCK) {
            center("ГОРИЗОНТ", -128,230,1.54f,WHITE);
            if (ms<4200) {
                center("Добро пожаловать, "+name,99,312,1.27f,WHITE);
                center("Инженер GregTech   /   Смена зарегистрирована",120,312,.99f,ICE);
            } else if (ms<8600) {
                center(stage==9?"«Аврора» запущена":"Задача смены   /   Реактор «Аврора»",99,312,1.22f,WHITE);
                center(stage==9?"Энергоснабжение станции восстановлено":
                        "Доставляйте компоненты с Normal и Expert",120,307,1.01f,stage==0?GOLD:ICE);
            } else {
                center(stage==9?"История станции":"Маршрут к реактору",99,310,1.22f,WHITE);
                center(stage==9?"Посетите стену инженеров":"После стыковки следуйте за подсветкой",120,304,1.01f,ICE);
            }
        }
    }
}
