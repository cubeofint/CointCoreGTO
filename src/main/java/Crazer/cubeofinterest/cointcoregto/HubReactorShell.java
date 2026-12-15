package Crazer.cubeofinterest.cointcoregto;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import static Crazer.cubeofinterest.cointcoregto.HubReactorBlueprint.*;

/** One immutable part order per installation. A saved mask must never be applied to a different hull. */
enum HubReactorShell {
    CLASSIC("Классика",PARTS),
    CERAMIC("Полярис",build()),
    INDUSTRIAL("Полярис · XTones",panel(CERAMIC.parts)),
    AURORA("Аврора",HubReactorAurora.build(),HubReactorAurora.RADIUS,HubReactorAurora.HEIGHT,HubReactorAurora.CORE_Y),
    AURORA_INDUSTRIAL("Аврора · XTones",panel(AURORA.parts),AURORA.radius,AURORA.height,AURORA.coreY);

    final String title;
    final List<Part> parts;
    final int layout;
    final int radius,height,coreY;
    final List<String> materials;

    HubReactorShell(String title,List<Part> parts){
        this(title,parts,RADIUS,HEIGHT,19);
    }

    HubReactorShell(String title,List<Part> parts,int radius,int height,int coreY){
        this.title=title;
        this.parts=parts;
        this.radius=radius;
        this.height=height;
        this.coreY=coreY;
        layout=parts.hashCode();
        materials=parts.stream().map(Part::block).distinct().toList();
    }

    private static final HubReactorShell[] LAYOUTS=values();

    static HubReactorShell saved(int id){
        for(var shell:LAYOUTS)if(shell.layout==id)return shell;
        return null;
    }

    static HubReactorShell choose(Predicate<String> available){
        return AURORA_INDUSTRIAL.materials.stream().allMatch(available)?AURORA_INDUSTRIAL:AURORA;
    }

    String dimensions(){
        int size=2*radius+1;
        return size+"×"+size+"×"+height;
    }

    /** A view without a site previews the current model. Unknown saved layouts never use this fallback. */
    interface Sized {
        int layout();
        private HubReactorShell geometry() { return layout()==0 ? AURORA : saved(layout()); }
        default int radius() { return geometry().radius; }
        default int height() { return geometry().height; }
        default int coreY() { return geometry().coreY; }
    }

    private static final String ARMOR="minecraft:white_concrete", SILVER="minecraft:smooth_stone",
            FRAME="minecraft:polished_deepslate", RIB="minecraft:deepslate_tiles",
            VOID="minecraft:black_concrete", VENT="minecraft:polished_blackstone", BRASS="minecraft:waxed_cut_copper",
            ICE="minecraft:sea_lantern", FIRE="minecraft:ochre_froglight";

    private static List<Part> panel(List<Part> base){
        var finish=Map.of(ARMOR,"zane_block_0", SILVER,"lave_block_1", FRAME,"azur_block_10",
                RIB,"tank_block_7", VOID,"azur_block_14", VENT,"vect_block_1", BRASS,"sols_block_10");
        return base.stream().map(p->{
            String id=finish.get(p.block());
            return id==null?p:new Part(p.x(),p.y(),p.z(),"xtonesreworked:"+id,p.side(),p.threshold());
        }).toList();
    }

    private record Circuit(String stripe,String lamp,String glass){}
    private static List<Part> build(){
        var circuits=List.of(new Circuit("minecraft:light_blue_concrete",ICE,"minecraft:light_blue_stained_glass"),
                new Circuit("minecraft:orange_concrete",FIRE,"minecraft:orange_stained_glass"),
                new Circuit(SILVER,ICE,"minecraft:light_gray_stained_glass"));
        var result=new ArrayList<Part>();
        for(int y=0;y<HEIGHT;y++)for(int x=-RADIUS;x<=RADIUS;x++)for(int z=-RADIUS;z<=RADIUS;z++){
            int side=x<0?0:x>0?1:2;
            var circuit=circuits.get(side);
            int a=Math.abs(x), b=Math.abs(z);
            int radius=(int)Math.round(Math.sqrt(a*a+b*b)), axis=Math.min(a,b), diagonal=Math.abs(a-b);
            String material;
            if(y<3)material=deck(y,radius,axis,diagonal,circuit);
            else if(y<=10 || y>=28 && y<=35)
                material=collar(Math.min(y,38-y),radius,axis,diagonal,circuit);
            else if(y<28)material=pylon(a,Math.abs(y-19),b,circuit);
            else material=crown(y,radius,axis,diagonal,circuit);
            if(material!=null)result.add(new Part(x,y,z,material,side,threshold(y,radius)));
        }
        return List.copyOf(result);
    }

    private static String deck(int y,int r,int axis,int diagonal,Circuit c){
        if(r>15)return null;
        boolean foot=axis<=1 || diagonal<=2;
        if(y==0)return r==15?RIB:FRAME;
        if(y==1){
            if(r==15)return foot?SILVER:null;
            if(r==14)return foot?ARMOR:c.lamp;
            return VOID;
        }
        if(r==15)return foot?FRAME:null;
        if(r==14)return foot?c.stripe:SILVER;
        if(axis==0 || diagonal==0)return c.lamp;
        if(r==13)return VOID;
        return r==11?BRASS:RIB;
    }

    // Two recessed annular coils, eight ceramic shoes and a stepped nozzle on the beam axis.
    private static String collar(int y,int r,int axis,int diagonal,Circuit c){
        boolean spoke=axis<=1 || diagonal<=1;
        boolean shoe=axis<=2 || diagonal<=3;
        if(r<6){
            if(r<=1)return y==10?ICE:FRAME;
            if(r==2)return y>=9?BRASS:RIB;
            if(y==10)return r==3?c.lamp:spoke?FRAME:null;
            if(y==9)return r==4?SILVER:VOID;
            if(y==8)return r==5?FRAME:ARMOR;
            return switch(y){case 4,6->c.lamp;case 5->c.glass;default->VENT;};
        }
        if(r<=8){
            if(y==10)return spoke?FRAME:null;
            if(y==4 || y==8)return spoke?BRASS:VENT;
            return spoke?(y==6?c.lamp:RIB):null;
        }
        if(r>14)return null;
        return switch(y){
            case 3 -> r<=12 ? (shoe?SILVER:FRAME):null;
            case 4 -> r==14 && !shoe?null:r>=13?(spoke?ARMOR:FRAME):RIB;
            case 5,7 -> r==14?(spoke?ARMOR:null):r==13?(shoe?SILVER:BRASS):FRAME;
            case 6 -> r==14?(spoke?c.stripe:null):r==13?(shoe?VOID:c.glass):r==12||r==9?c.lamp:VENT;
            case 8 -> r>=13?(shoe?ARMOR:FRAME):SILVER;
            case 9 -> r==14?null:r==13?(shoe?c.stripe:null):r==12?VOID:r==9?c.lamp:VENT;
            case 10 -> r>=13?null:r==12?(shoe?SILVER:null):r==11?FRAME:r==10?c.lamp:VOID;
            default -> null;
        };
    }

    // Bow out around the sphere. The two coloured conduits remain visible through the front windows.
    private static String pylon(int a,int dy,int b,Circuit c){
        if(a<9)return null;
        if(b<=2){
            if(a<10 || a>15 || a==15 && dy>=7)return null;
            if(a>=14 && b==2)return dy<=5 && dy%2==1?BRASS:null;
            if(a==15)return b==0?(dy<=5?c.lamp:FRAME):ARMOR;
            if(a==10)return b==0?c.lamp:VOID;
            if(b==2)return dy%3==0?SILVER:VENT;
            return a==13?c.stripe:FRAME;
        }
        int sweep=(dy*dy+8)/17;
        int u=a-(13-sweep), v=b-(6+sweep/2);
        if(Math.abs(u)>2 || Math.abs(v)>2 || Math.abs(u)+Math.abs(v)>3)return null;
        if(dy>=7)return Math.abs(u)==2 || Math.abs(v)==2?FRAME:dy==7?BRASS:RIB;
        if(v==2){
            if(u==0)return dy==0 || dy>=5?c.lamp:c.glass;
            return dy==0?BRASS:ARMOR;
        }
        if(v==1 && u==0)return c.lamp;
        if(u==2)return dy==0?BRASS:v==0?c.stripe:ARMOR;
        if(u==-2)return v==0?c.lamp:FRAME;
        if(v==-2)return dy%3==0?SILVER:VENT;
        return u==0?c.stripe:VOID;
    }

    private static String crown(int y,int r,int axis,int diagonal,Circuit c){
        int limit=switch(y){case 36->11;case 37->8;case 38->5;default->2;};
        if(r>limit)return null;
        if(r<=1)return y==39?ICE:BRASS;
        if(r==limit)return y==39?FRAME:axis==0 || diagonal==0?c.lamp:FRAME;
        if(r==limit-1)return c.stripe;
        if(axis<=1 || diagonal<=1)return y==37?SILVER:ARMOR;
        return VENT;
    }
}
