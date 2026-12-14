package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorEvents;
import Crazer.cubeofinterest.cointcoregto.HubReactorEvents.*;
import Crazer.cubeofinterest.cointcoregto.HubReactorMotion;
import Crazer.cubeofinterest.cointcoregto.HubReactorMotionNetwork.*;
import Crazer.cubeofinterest.cointcoregto.HubReactorSequence;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import static java.lang.Math.*;

/** Local sound and analytic particles. No entity creation, server ticks or network messages per effect. */
final class ClientHubReactorEvents {
    private final AudioClock clock=new AudioClock();
    private long epoch;
    private int phase;
    private boolean seen;
    private long lastSound=Long.MIN_VALUE;

    static SoundEvent sound(String id){
        var key=ResourceLocation.tryParse(id);
        return key==null?null:BuiltInRegistries.SOUND_EVENT.getOptional(key).orElse(null);
    }
    static void audition(Mark e){
        var sound=sound(e.sound());
        if(sound!=null)Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound,e.pitch(),e.amount()*.01f));
    }
    void tick(ClientLevel level,Live site,Asset asset,HubReactorMotion scene,boolean audible){
        int next=site.phase();
        long elapsed=(level.getGameTime()-site.epoch())*50;
        boolean active=HubReactorSequence.first(scene,next);
        if(!seen || phase!=next || epoch!=site.epoch()){
            clock.clear();
            // A first asset packet can be a new threshold or a late arrival at an already active site.
            if(site.starting() && active && elapsed<=1000)clock.start(0);
            phase=next;epoch=site.epoch();seen=true;
        }
        if(!active)return;
        clock.advance(scene,phase,elapsed,(e,at)->{
            if(!audible || level.getGameTime()<lastSound+3)return;
            var sound=sound(e.sound());
            if(sound==null)return;
            var frame=HubReactorSequence.sample(scene,phase,at);
            var p=anchor(scene,ClientHubReactorMotionModel.matrices(scene,frame),e);
            var size=asset.layout();int turns=site.turns();
            int w=turns%2==0?size.width():size.depth(),d=turns%2==0?size.depth():size.width();
            p.sub((size.width()-1)*.5f,0,(size.depth()-1)*.5f).rotateY((float)(-PI*.5*turns));
            var center=site.center();
            double x=center.getX()+w%2*.5+p.x,y=center.getY()+.5+p.y,z=center.getZ()+d%2*.5+p.z;
            if(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().distanceToSqr(x,y,z)>32*32)return;
            lastSound=level.getGameTime();
            level.playLocalSound(x,y,z,sound,SoundSource.BLOCKS,e.amount()*.01f,e.pitch(),false);
        });
    }

    private static Vector3f anchor(HubReactorMotion scene,Matrix4f[] parts,Mark e){
        var p=scene.parts().get(e.part()).pivot().add(e.offset());
        return parts[e.part()].transformPosition(p.x(),p.y(),p.z(),new Vector3f());
    }
    static void draw(Matrix4f camera,MultiBufferSource buffers,HubReactorMotion scene,Matrix4f[] parts,int first,long elapsed){
        if(parts==null || elapsed<0)return;
        var batch=new Batch(camera,buffers);
        HubReactorEvents.visit(scene,first,elapsed-HubReactorEvents.TAIL,elapsed,(e,time)->{
            long age=elapsed-time;
            if(age<e.duration() && batch.remaining>0)batch.emit(anchor(scene,parts,e),e,(float)age/e.duration());
        });
    }

    /** Fixed work budget even for overlapping loops. Each frame depends only on the sampled time. */
    private static final class Batch {
        private final Matrix4f camera;
        private final MultiBufferSource buffers;
        private VertexConsumer mesh;
        private int remaining=640;
        private final Vector3f right,up;
        Batch(Matrix4f m,MultiBufferSource buffers){
            this.camera=m;this.buffers=buffers;
            right=new Vector3f(m.m00(),m.m10(),m.m20()).normalize();
            up=new Vector3f(m.m01(),m.m11(),m.m21()).normalize();
        }
        private void emit(Vector3f p,Mark e,float t){
            if(mesh==null)mesh=buffers.getBuffer(RenderType.debugQuads());
            float fade=(1-t)*(1-t),reach=1-fade;
            if(e.lane()==Lane.FLASH){
                float a=e.amount()*.01f*fade,r=e.radius();
                if(e.style()==Style.PULSE){
                    for(int i=6;i>0;i--)disc(p,r*(.5f+.5f*reach)*i/6,a*(i<3?.65f:.26f),i==1?0xffffff:e.rgb());
                }
                ring(p,r*(.12f+.88f*reach),r*.12f*fade,a,e.rgb());
                return;
            }
            float size=min(.135f,.04f+e.radius()*.017f)*(1-.66f*t);
            for(int i=0;i<e.amount() && remaining>0;i++){
                double angle=i*2.39996323+e.ms()*.013;
                double y=1-2*(i+.5)/e.amount();
                double radial=sqrt(1-y*y);
                float r=e.radius()*reach*(.78f+.22f*(float)sin(i*42.15));
                if(e.style()==Style.RING){
                    angle=i*2*PI/e.amount()+t*.67;radial=1;y=.07*sin(angle*4+t*PI);r=e.radius()*(.2f+.8f*reach);
                }else if(e.style()==Style.STREAM){
                    angle+=4*t;radial=.18;y=(t+i*.618034)%1;r=e.radius();
                }
                float x=p.x+(float)(cos(angle)*radial*r),z=p.z+(float)(sin(angle)*radial*r);
                float h=p.y+(float)y*r-(e.style()==Style.SPARK?t*t*e.radius()*.28f:0);
                float s=size*(1+.36f*(float)sin(angle*7+18*t));
                dot(x,h,z,s*2.3f,rgba(e.rgb(),.21f*(1-t)));
                dot(x,h,z,s,rgba(e.rgb(),1-t*t));
                dot(x,h,z,s*.53f,rgba(0xffffff,fade));
            }
        }
        private static int rgba(int color,float opacity){return color | ((int)(255*opacity)<<24);}
        private void point(float x,float y,float z,float u,float v,int color){
            mesh.vertex(camera,x+right.x*u+up.x*v,y+right.y*u+up.y*v,z+right.z*u+up.z*v).color(color).endVertex();
        }
        private void dot(float x,float y,float z,float s,int color){
            if(remaining--<=0)return;
            point(x,y,z,-s,0,color);point(x,y,z,0,-s,color);point(x,y,z,s,0,color);point(x,y,z,0,s,color);
        }
        private void disc(Vector3f p,float r,float a,int rgb){
            for(int i=0;i<24 && remaining>0;i++,remaining--){
                double u=i*PI/12,v=(i+1)*PI/12;
                point(p.x,p.y,p.z,0,0,rgba(rgb,a));
                point(p.x,p.y,p.z,r*(float)cos(u),r*(float)sin(u),rgb);
                point(p.x,p.y,p.z,r*(float)cos(v),r*(float)sin(v),rgb);
                point(p.x,p.y,p.z,0,0,rgba(rgb,a));
            }
        }
        private void ring(Vector3f p,float r,float width,float a,int rgb){
            for(int i=0;i<48 && remaining>0;i++,remaining--){
                double u=i*PI/24,v=(i+1)*PI/24;
                arc(p,r-width,u,rgb);arc(p,r,u,rgba(rgb,a));arc(p,r,v,rgba(rgb,a));arc(p,r-width,v,rgb);
            }
        }
        private void arc(Vector3f p,float r,double angle,int color){
            mesh.vertex(camera,p.x+r*(float)cos(angle),p.y,p.z+r*(float)sin(angle)).color(color).endVertex();
        }
    }
}
