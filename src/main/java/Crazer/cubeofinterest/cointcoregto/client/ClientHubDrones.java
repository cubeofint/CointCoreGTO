package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubEchoClock;

import static java.lang.Math.*;

/** Local maintenance cycles on the clear sides of the arrival aisle, gallery and quays. */
abstract class ClientHubDrones extends ClientHubTelescope {
    float signalAge=-1;
    private record Lane(double x,double from,double to,boolean freight,int offset) {}
    private static final Lane[] LANES={
            new Lane(-4.6,138,126,false,0), new Lane(4.6,131,109,true,14),
            new Lane(-4,96,60,true,7), new Lane(4,70,94,false,23),
            new Lane(-94,-4,-19,false,12), new Lane(94,-4,-19,true,26),
            new Lane(-4,-68,-130,true,30), new Lane(4,-158,-135,false,4)
    };

    final void drones(double now,double px,double py,double pz,boolean restored,boolean lights) {
        for (Lane lane:LANES) {
            double x=lane.x+.5,z0=lane.from+.5,z1=lane.to+.5;
            if (near(x,112.3,z0,2,56)) {
                frame(x,112,z0,0,1);
                box(0,.085,0,1.56,.16,1.56,DARK);
                box(0,.18,0,1.33,.06,1.33,STEEL);
                band(0,.22,0,.59,.08,36,restored && lights?CYAN:FRAME);
                for (int i=-1;i<=1;i+=2) {
                    box(.71*i,.25,0,.14,.26,1.28,SILVER);
                    box(.71*i,.39,0,.08,.04,.86,restored && lights?MINT:DARK);
                }
            }
            // Two battery-powered welders keep working in the hall and on the Normal quay.
            if (!restored && lane!=LANES[0] && lane!=LANES[4]) continue;
            boolean signal=lane==LANES[0] && signalAge>=0;
            double hold=signal?ease(signalAge/30)*ease((180-signalAge)/40):0;
            double t=(now+lane.offset)%36;
            double f=ease((t-4)/9)-ease((t-21)/11);
            double z=z0+(z1-z0)*f;
            double lift=ease((t-2)/2)-ease((t-32)/2);
            double work=ease((t-13)/1.5)-ease((t-19.5)/1.5);
            double y=112.68+lift*(2.04+.10*sin(now*3+lane.offset))-1.55*work;
            if (abs(x)>90) y+=1.2*ease((4-abs(z+7.5))/2);
            z+=(132-z)*hold;
            y+=(114.6-y)*hold;
            if (!near(x,y,z,2.4,64)) continue;
            boolean carry=lane.freight && t<15;
            double face=copySign(PI*.5,z0-z1);
            double angle=face+PI*(ease((t-19.5)/2)-ease((t-32)/2));
            double dist=hypot(px-x,pz-z);
            double scan=lift*(1-work)*ease((5.5-dist)/2)*ease(dist/.8)*ease((4-abs(py-y))/2);
            double diff=atan2(z-pz,px-x)-angle;
            angle+=atan2(sin(diff),cos(diff))*scan*(1-hold);
            if (signal) angle+=atan2(sin(-PI*.5-angle),cos(-PI*.5-angle))*hold;
            frame(x,y,z,angle,1);
            int light=restored?(lane.freight?GOLD:CYAN):RED;
            boolean flash=signal && signalAge>=30 && signalAge<110 && HubEchoClock.lit(signalAge-30);
            if (signal && hold>.5) light=flash?WHITE:0xb088ff;
            body(now,light,dist<30);
            if (signal && hold>.01) {
                for (int j=0;j<3;j++) {
                    double p=(signalAge*.017+j/3d)%1;
                    band(0,.37+.9*p,0,.26+p*.69,.037,28,((int)(155*(1-p)*hold)+1)<<24|0xbc92ff);
                }
                if (flash) glow(.53,.08,0,.55,0xd990ff);
                continue;
            }
            if (restored && scan>.85 && dist>1.3) {
                double offset=py-y-.22+.65*sin(5*t);
                v(.48,.08,0,0x7136fdfc); v(dist,offset,-.43,0x1136fdfc);
                v(dist,offset,.43,0x1136fdfc); v(.48,.08,0,0x7136fdfc);
                strip(dist,offset,-.43,dist,offset,.43,.009,0x7644e9ff);
            }
            if (lane.freight) {
                if (carry && t>2) crate(0,-.52*ease((t-2)*1.5),0,.64,GOLD);
                if (t>=15 && t<20) {
                    frame(x,112.25+(1-ease((t-15)/.55))*.37,z1,face,1);
                    crate(0,0,0,.64,GOLD);
                }
            } else if (work>0) {
                double tx=.47+.27*sin(t*4),tz=.14*cos(t*4),ty=112.035-y;
                strip(.23,-.17,0,.71,-.43,0,.068,SILVER);
                box(.71,-.43,0,.19,.19,.19,SEA);
                strip(.71,-.43,0,tx,-.47+(ty+.65)*work,tz,.045,STEEL);
                if (work>.99 && sin(t*31)>-.62) {
                    strip(tx,ty+.19,tz,tx,ty,tz,.024,WHITE);
                    glow(tx,ty+.04,tz,.29+.08*sin(t*67),CYAN);
                    for (int j=0;j<14;j++) {
                        double u=(t*2.7+j*.237)%1,dx=sin(j*3.7)*.8,dz=cos(j*3.7)*.8;
                        double sy=ty+u*(1-u)*(1+j*.077);
                        strip(tx+dx*u,sy,tz+dz*u,tx+dx*(u+.064),sy+.055*(1-2*u),tz+dz*(u+.064),
                                .009,j%3==0?WHITE:GOLD);
                    }
                }
            }
        }
    }

    private void body(double t,int light,boolean close) {
        box(0,0,0,.81,.45,.69,FRAME);
        box(-.04,.24,0,.75,.115,.63,ICE);
        box(-.03,-.21,0,.65,.14,.58,STEEL);
        box(.39,.052,0,.1,.29,.57,DARK);
        box(.451,.076,0,.03,.096,.33,light);
        box(.475,.076,0,.025,.115,.10,WHITE);
        glow(.49,.08,0,.16,light);
        for (int s=-1;s<=1;s+=2) {
            box(0,.02,s*.412,.45,.17,.22,STEEL);
            box(-.04,.054,s*.52,.79,.24,.24,ICE);
            box(-.04,.055,s*.647,.57,.11,.025,FRAME);
            box(-.04,.055,s*.665,.4,.042,.016,light);
            for (int j=-1;j<=1;j+=2) {
                double tx=j*.286-.04,tz=s*.52;
                box(tx,-.126,tz,.20,.14,.225,DARK);
                box(tx,-.208,tz,.15,.046,.16,CYAN);
                if (close) {
                    box(tx,-.259,tz,.11,.08+.045*sin(t*19+j+s),.12,0x783efaff);
                    glow(tx,-.25,tz,.112,CYAN);
                }
            }
            if (close) {
                box(-.02,.302,s*.206,.66,.021,.063,light);
                box(-.445,.1,s*.18,.067,.067,.14,s==1?RED:MINT);
            }
        }
        if (close) {
            // Sensor bezel, heat exchanger, front fan shrouds and rear service hatch.
            box(.459,.073,0,.036,.196,.222,STEEL);
            box(.483,.073,0,.023,.146,.17,SEA);
            box(.50,.073,0,.03,.105,.113,WHITE);
            box(-.414,-.013,0,.046,.265,.47,STEEL);
            box(-.441,-.017,0,.024,.191,.396,DARK);
            for (int i=-2;i<=2;i++)
                box(-.462,-.013,i*.067,.025,.157,.023,i==0?light:SILVER);
            for (int s=-1;s<=1;s+=2) {
                box(.344,.056,s*.52,.034,.18,.193,STEEL);
                box(.37,.056,s*.52,.026,.13,.142,DARK);
                box(.39,.056,s*.52,.018,.036,.102,light);
                box(.025,.186,s*.52,.48,.034,.175,STEEL);
                for (int j=-1;j<=1;j++) {
                    box(.024+j*.115,.21,s*.52,.045,.02,.143,FRAME);
                    box(-.248+j*.053,.052,s*.67,.021,.11,.015,DARK);
                }
                box(.35,-.143,s*.22,.19,.04,.061,SILVER);
                box(-.21,-.064,s*.42,.084,.093,.2,DARK);
            }
            for (int k=-2;k<=2;k++) box(.077*k-.075,.309,0,.049,.021,.21,FRAME);
            strip(-.25,.25,0,-.35,.49,0,.021,SILVER);
            box(-.35,.49,0,.06,.062,.06,sin(t*6)>.4?RED:GOLD);
        }
    }

    void crate(double x,double y,double z,double size,int accent) {
        box(x,y,z,size,size*.74,size*.72,FRAME);
        for (int s=-1;s<=1;s+=2) {
            box(x,y,z+size*.367*s,size*.88,size*.59,size*.03,accent);
            box(x+size*.356*s,y,z,size*.10,size*.81,size*.81,STEEL);
        }
    }
}
