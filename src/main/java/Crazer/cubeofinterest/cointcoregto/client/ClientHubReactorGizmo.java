package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorMotion;
import Crazer.cubeofinterest.cointcoregto.HubReactorSequence.Frame;
import Crazer.cubeofinterest.cointcoregto.HubReactorMotionNetwork.Asset;
import com.mojang.math.Axis;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;

import static Crazer.cubeofinterest.cointcoregto.HubReactorMotion.*;

/** Orthographic stage. Handles are projected from the selected bone's parent frame. */
final class ClientHubReactorGizmo {
    private static final int[] TINT={0xffff6d70,0xff64f7aa,0xff55bbff};
    final Asset asset;
    float pitch=.29f,yaw=-.48f,zoom=1,panX,panY;
    int x,y,w,h,axis=-1;
    private Matrix4f frame;
    private Matrix4f[] transforms;
    private final ArrayList<Handle> handles=new ArrayList<>();
    private record Handle(int axis,Vector3f from,Vector3f to,float units){}
    private Handle chosen;
    private double mx,my;
    private Vec initial;
    private float radius,cx,cy,cz;

    ClientHubReactorGizmo(Asset asset) {this.asset=asset;reset();}
    void reset() {
        var s=asset.layout();
        yaw=-.48f;pitch=.29f;zoom=1;panX=panY=0;
        cx=(s.width()-1)*.5f;cy=(s.height()-1)*.5f;cz=(s.depth()-1)*.5f;
        radius=.65f*Math.max(s.width(),Math.max(s.height(),s.depth()));
    }
    void fit(HubReactorMotion motion) {
        reset();
        var s=asset.layout();
        Vector3f lo=new Vector3f(-.5f),hi=new Vector3f(s.width()-.5f,s.height()-.5f,s.depth()-.5f);
        Vector3f point=new Vector3f();
        for(int i=0;i<=8;i++){
            var pose=ClientHubReactorMotionModel.matrices(motion,motion.clip().length()*i/8);
            for(var c:motion.cubes()){
                var matrix=cubeMatrix(pose[c.part()],c);
                for(int corner=0;corner<8;corner++){
                    matrix.transformPosition((corner&1)==0?c.from().x():c.to().x(),(corner&2)==0?c.from().y():c.to().y(),
                            (corner&4)==0?c.from().z():c.to().z(),point);
                    lo.min(point);hi.max(point);
                }
            }
            for(int j=0;j<motion.parts().size();j++)for(int cell:motion.parts().get(j).cells()){
                point=project(pose[j],ClientHubReactorMotionModel.point(cell,asset));
                lo.min(point);hi.max(point);
            }
        }
        cx=(hi.x+lo.x)*.5f;cy=(hi.y+lo.y)*.5f;cz=(hi.z+lo.z)*.5f;
        radius=Math.max(.5f,Math.max((hi.x-lo.x)*.45f,Math.max((hi.y-lo.y)*.53f,(hi.z-lo.z)*.48f)));
    }
    private static Matrix4f cubeMatrix(Matrix4f parent,Cube cube){
        var p=cube.pivot();var r=cube.rotation();float k=(float)Math.PI/180;
        return new Matrix4f(parent).translate(p.x(),p.y(),p.z()).rotateZYX(k*r.z(),k*r.y(),k*r.x()).translate(-p.x(),-p.y(),-p.z());
    }
    boolean inside(double u,double v) {return u>=x && u<x+w && v>=y && v<y+h;}
    private static Vector3f project(Matrix4f m,Vec p) {return m.transformPosition(p.x(),p.y(),p.z(),new Vector3f());}
    void draw(GuiGraphics g,ClientHubReactorMotionModel renderer,HubReactorMotion scene,int ms,int selected,Track track,boolean pivot,
              boolean picking,Vec corner,boolean clean,long clock) {
        draw(g,renderer,scene,new Frame(0,scene.active(),ms,ms,false,-1,1),selected,track,pivot,picking,corner,clean,-1,clock);
    }
    void draw(GuiGraphics g,ClientHubReactorMotionModel renderer,HubReactorMotion scene,Frame sample,int selected,Track track,
              boolean pivot,boolean picking,Vec corner,boolean clean,int first,long clock) {
        g.fillGradient(x,y,x+w,y+h,0xff060d1d,0xff142e4d);
        for(int i=1;i<94;i++){
            int u=x+(i*137)%w,v=y+(i*i*31)%h;
            g.fill(u,v,u+1,v+1,0x897c9bbb);
        }
        g.enableScissor(x,y,x+w,y+h);g.flush();
        var stack=g.pose();stack.pushPose();
        float scale=zoom*.4f*Math.min(w,h)/Math.max(.5f,radius);
        handles.clear();
        try {
            stack.translate(x+w*.5f+panX,y+h*.5f+panY,110);
            stack.scale(scale,-scale,Math.min(scale,70/radius));
            stack.mulPose(Axis.XP.rotation(pitch));stack.mulPose(Axis.YP.rotation(yaw));
            stack.translate(-cx,-cy,-cz);
            frame=new Matrix4f(stack.last().pose());
            transforms=sample==null?null:ClientHubReactorMotionModel.matrices(scene,sample);
            renderer.draw(stack,g.bufferSource(),scene,transforms,true);
            if(!picking)ClientHubReactorEvents.draw(frame,g.bufferSource(),scene,transforms,first,clock);
        }finally{stack.popPose();g.flush();}
        stack.pushPose();stack.translate(0,0,290);
        try {
            if(picking && corner!=null){
                var p=project(frame,corner);int u=Math.round(p.x),v=Math.round(p.y);
                g.fill(u-4,v-4,u+5,v+5,0xffffbd48);g.fill(u-2,v-2,u+3,v+3,0xff122541);
            }
            if(clean || picking || selected<0)return;
            Part part=scene.parts().get(selected);
            var matrix=new Matrix4f(frame);
            if(part.parent()>=0)matrix.mul(transforms[part.parent()]);
            var center=project(matrix,part.pivot().add(scene.clip().sample(selected,Track.POSITION,sample.ms())));
            float range=Math.min(41,Math.min(w,h)*.24f);
            var vectors=new Vector3f[3];
            for(int i=0;i<3;i++){
                vectors[i]=matrix.transformDirection(new Vector3f().setComponent(i,1));
                float len=(float)Math.hypot(vectors[i].x,vectors[i].y);
                if(len>.001f)vectors[i].mul(range/len);
            }
            for(int i=2;i>=0;i--){
                if(track==Track.ROTATION && !pivot) {
                    var u=vectors[(i+1)%3];var v=vectors[(i+2)%3];
                    float size=.78f+.11f*i;
                    Vector3f last=null;
                    for(int j=0;j<=60;j++){
                        float ang=(float)Math.PI*2*j/60;
                        var p=new Vector3f(center).fma(size*Mth.cos(ang),u).fma(size*Mth.sin(ang),v);
                        if(last!=null)segment(g,i,last,p,6);
                        last=p;
                    }
                }else{
                    var tip=new Vector3f(center).add(vectors[i]);
                    segment(g,i,center,tip,track==Track.SCALE&&!pivot?1:range/scale);
                    int a=Math.round(tip.x),b=Math.round(tip.y);
                    g.fill(a-3,b-3,a+4,b+4,TINT[i]);
                    g.drawString(net.minecraft.client.Minecraft.getInstance().font,"XYZ".substring(i,i+1),a+5,b-4,TINT[i],true);
                }
            }
            int u=Math.round(center.x),v=Math.round(center.y);
            g.fill(u-2,v-2,u+3,v+3,pivot?0xffffc369:0xffffffff);
        }finally{stack.popPose();g.flush();g.disableScissor();}
    }
    private void segment(GuiGraphics g,int i,Vector3f a,Vector3f b,float units) {
        float dx=b.x-a.x,dy=b.y-a.y,len=(float)Math.hypot(dx,dy);
        if(len<.01f)return;
        handles.add(new Handle(i,a,b,units));
        var pose=g.pose();pose.pushPose();
        pose.translate(a.x,a.y,0);pose.mulPose(Axis.ZP.rotation((float)Math.atan2(dy,dx)));
        g.fill(0,-1,(int)Math.ceil(len),axis==i?2:1,axis==i?0xffffd675:TINT[i]);
        pose.popPose();
    }
    boolean grab(double u,double v,Vec value) {
        double best=6;
        chosen=null;axis=-1;
        for(var a:handles){
            double dx=a.to.x-a.from.x,dy=a.to.y-a.from.y;
            double f=Mth.clamp(((u-a.from.x)*dx+(v-a.from.y)*dy)/(dx*dx+dy*dy),0,1);
            double distance=Math.hypot(u-a.from.x-f*dx,v-a.from.y-f*dy);
            if(distance<best){best=distance;chosen=a;axis=a.axis;}
        }
        mx=u;my=v;initial=value;
        return chosen!=null;
    }
    Vec drag(double u,double v,float min,float max,boolean fine){
        var a=chosen;
        double dx=a.to.x-a.from.x,dy=a.to.y-a.from.y;
        float delta=(float)(((u-mx)*dx+(v-my)*dy)/(dx*dx+dy*dy)*a.units);
        float step=max>128?(fine?.1f:1f):(fine?.01f:1/16f);
        float value=initial.at(axis)+Math.round(delta*(fine?.2f:1f)/step)*step;
        return initial.set(axis,Mth.clamp(value,min,max));
    }
    // Project the click ray through each axis-aligned local box, retaining the frontmost hit.
    private static float hit(Matrix4f inverse,double x,double y,Vec from,Vec to) {
        var p=inverse.transformPosition((float)x,(float)y,0,new Vector3f());
        var d=inverse.transformDirection(new Vector3f(0,0,1));
        float near=-Float.MAX_VALUE,far=Float.MAX_VALUE;
        for(int i=0;i<3;i++){
            float a=from.at(i)-p.get(i),b=to.at(i)-p.get(i),v=d.get(i);
            if(Math.abs(v)<1e-7f){if(a*b>0)return -Float.MAX_VALUE;continue;}
            near=Math.max(near,Math.min(a/v,b/v));far=Math.min(far,Math.max(a/v,b/v));
        }
        return near>far?-Float.MAX_VALUE:far;
    }
    int pick(double u,double v,HubReactorMotion scene,boolean blocks) {
        if(frame==null || transforms.length!=scene.parts().size())return -1;
        int selected=-1;float depth=-Float.MAX_VALUE;
        Vec half=ONE.mul(.5f);
        if(blocks){
            var inverse=new Matrix4f(frame).invert();
            var mask=scene.cells();
            for(int cell:asset.cells())if(!mask.get(cell)){
                Vec a=ClientHubReactorMotionModel.point(cell,asset);
                float z=hit(inverse,u,v,a.add(half.mul(-1)),a.add(half));
                if(z>depth){depth=z;selected=cell;}
            }
        }else{
            for(int i=0;i<scene.parts().size();i++) {
                var inverse=new Matrix4f(frame).mul(transforms[i]).invert();
                for(int cell:scene.parts().get(i).cells()){
                    Vec a=ClientHubReactorMotionModel.point(cell,asset);
                    float z=hit(inverse,u,v,a.add(half.mul(-1)),a.add(half));
                    if(z>depth){depth=z;selected=i;}
                }
            }
            for(int i=0;i<scene.cubes().size();i++){
                var c=scene.cubes().get(i);
                var inverse=cubeMatrix(new Matrix4f(frame).mul(transforms[c.part()]),c).invert();
                float z=hit(inverse,u,v,c.from(),c.to());
                if(z>depth){depth=z;selected=i+PARTS;}
            }
        }
        return selected;
    }
}
