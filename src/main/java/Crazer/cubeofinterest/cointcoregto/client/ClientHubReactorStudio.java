package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.*;
import Crazer.cubeofinterest.cointcoregto.HubReactorArchitectNetwork.Card;
import Crazer.cubeofinterest.cointcoregto.HubReactorMotionNetwork.Asset;
import Crazer.cubeofinterest.cointcoregto.HubReactorSequence.Cue;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import org.lwjgl.glfw.GLFW;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static Crazer.cubeofinterest.cointcoregto.HubReactorMotion.*;
import static Crazer.cubeofinterest.cointcoregto.client.ClientHubReactor.box;

public final class ClientHubReactorStudio extends Screen {
    private final Screen parent;
    private final Card card;
    private final Connection connection;
    ClientHubReactorStudio(Screen parent,Card card){
        super(Component.literal("Студия анимации"));
        this.parent=parent;this.card=card;connection=ClientHub.connection();
    }

    private enum View { EDIT, FILES, PICK, CONFIG, PARTS, EXIT, CLEAR, REMOVE, SEQUENCE }
    private Sequencer sequence;
    private View view=View.EDIT;
    private Asset asset;
    private ClientHubReactorMotionModel renderer;
    private ClientHubReactorGizmo gizmo;
    private HubReactorMotion scene=EMPTY,saved=EMPTY;
    private long waitUntil,playStart;
    private int selected=-1,ms,drag,page,picked=-1;
    private Track track=Track.POSITION;
    private Ease ease=Ease.LINEAR;
    private boolean playing,pivot,clean,syncing;
    private String message="";
    private Vec corner;
    private final ArrayList<EditBox> fields=new ArrayList<>();
    private final ArrayDeque<Snapshot> history=new ArrayDeque<>();
    private List<Path> files=List.of();
    private record Snapshot(HubReactorMotion model,int part,int ms,Track track) {}
    private static final int TEXT=0xffeff7ff,MUTED=0xffa4bdd9,CYAN=0xff5fe6ff,GOLD=0xffffbd5c,LINE=0xff294462,BLUE=0xff2263db;
    private int l,r,top,footer,split,timeline,rail,row,head,bh;
    private Button save,undo,play,key,del,curve;

    void load(){
        waitUntil=Util.getMillis()+15000;
        HubReactorMotionNetwork.load(card.id());rebuildWidgets();
    }
    void accept(Asset reply){
        if(!card.id().equals(reply.id()) || waitUntil==0)return;
        waitUntil=0;message=reply.message();
        if(reply.layout()!=null){
            try{
                var next=HubReactorMotionCodec.decode(reply.bytes());
                var model=new ClientHubReactorMotionModel(reply);
                try {model.prepare(next);} catch(RuntimeException ex){model.close();throw ex;}
                if(renderer!=null)renderer.close();
                asset=reply;renderer=model;scene=saved=next;
                if(gizmo==null){gizmo=new ClientHubReactorGizmo(asset);gizmo.fit(scene);}
                selected=scene.empty()?-1:Mth.clamp(selected,0,scene.parts().size()-1);
                ms=Math.min(ms,scene.clip().length());history.clear();
            }catch(RuntimeException ex){message="Не удалось загрузить сцену. Проверь текстуры.";}
        }
        rebuildWidgets();
    }
    @Override public boolean isPauseScreen(){return false;}
    @Override public void removed(){if(renderer!=null)renderer.close();}
    @Override public void tick(){
        if(connection!=ClientHub.connection()||!connection.isConnected()){minecraft.setScreen(null);return;}
        if(waitUntil!=0 && Util.getMillis()>waitUntil){waitUntil=0;message="Нет ответа хаба. Открой студию заново.";rebuildWidgets();}
        fields.forEach(EditBox::tick);
    }
    private void save(){
        stop();
        if(!validFields())return;
        var data=HubReactorMotionCodec.encode(scene);
        HubReactorMotionNetwork.upload(card.id(),asset.revision(),data);
        waitUntil=Util.getMillis()+20000;rebuildWidgets();
    }
    private void show(View next){
        stop();view=next;page=0;corner=null;message="";rebuildWidgets();
    }
    @Override public void onClose(){
        if(waitUntil!=0)return;
        if(view==View.SEQUENCE)sequence=null;
        if(view!=View.EDIT){show(View.EDIT);return;}
        if(scene!=saved){show(View.EXIT);return;}
        minecraft.setScreen(parent);
    }
    private void remember(){
        history.addLast(new Snapshot(scene,selected,ms,track));
        if(history.size()>32)history.removeFirst();
    }
    private void undo(){
        stop();
        if(history.isEmpty())return;
        var s=history.removeLast();scene=s.model;selected=s.part;ms=s.ms;track=s.track;
        pivot=false;picked=-1;renderer.prepare(scene);show(View.EDIT);
    }
    private void stop(){playing=false;}
    private void toggle(){
        if(playing){stop();sync();return;}
        if(ms>=scene.clip().length())ms=0;
        playStart=Util.getMillis()-ms;playing=true;setFocused(null);sync();
    }
    private void select(int part){
        selected=part;stop();pivot=false;picked=-1;show(View.EDIT);
    }
    private Part current(){return scene.parts().get(selected);}
    private Vec value(){return pivot?current().pivot():scene.clip().sample(selected,track,ms);}
    private void property(Vec v){
        if(pivot){
            var p=current();scene=scene.change(selected,new Part(p.name(),p.parent(),v,p.base(),p.cells()));
        }else scene=scene.update(scene.clip().key(selected,track,ms,v,ease));
        message="";
    }
    private void changeKey(boolean remove){
        stop();remember();
        if(remove)scene=scene.update(scene.clip().key(selected,track,ms,null,ease));
        else property(value());
        sync();
    }
    private void channel(Track next,boolean anchor){
        stop();track=next;pivot=anchor;message="";rebuildWidgets();
    }
    private void cycleEase(){
        stop();ease=Ease.values()[(ease.ordinal()+1)%Ease.values().length];
        if(scene.clip().exact(selected,track,ms)!=null){remember();property(value());}
        sync();
    }
    private void changeClip(int delta){
        int next=Math.floorMod(scene.active()+delta,scene.clips().size());
        remember();scene=scene.choose(next,scene.start());ms=0;show(View.EDIT);
    }

    private Path folder() throws IOException{
        var dir=minecraft.gameDirectory.toPath().resolve("config/cointcoregto/models");
        Files.createDirectories(dir);return dir;
    }
    private static boolean modelFile(Path p){return p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".bbmodel");}
    private void browse(){
        try(var stream=Files.list(folder())){
            files=stream.filter(ClientHubReactorStudio::modelFile).sorted().toList();show(View.FILES);
        }catch(IOException ex){message="Нет доступа к папке моделей.";}
    }
    @Override public void onFilesDrop(List<Path> paths){
        if(asset==null || waitUntil!=0 || view!=View.EDIT && view!=View.FILES)return;
        if(paths.size()!=1 || !modelFile(paths.get(0))){message="Перетащи один файл .bbmodel.";return;}
        importFile(paths.get(0));
    }
    private void importFile(Path path){
        stop();
        try {
            if(!Files.isRegularFile(path,java.nio.file.LinkOption.NOFOLLOW_LINKS) || Files.size(path)>HubReactorBlockbench.FILE_LIMIT)
                throw new IllegalArgumentException("Нужен обычный файл .bbmodel до 8 МиБ.");
            String name=path.getFileName().toString();
            var size=asset.layout();
            var anchor=new Vec((size.width()-1)*.5f,size.height()-.5f,(size.depth()-1)*.5f);
            var result=HubReactorBlockbench.read(Files.readString(path),name.substring(0,name.length()-8),anchor,scene);
            renderer.prepare(result.scene());
            remember();scene=result.scene();ms=0;track=Track.POSITION;
            gizmo.fit(scene);select(result.first());
            message="Импорт · "+scene.cubes().size()+" куб. · "+result.clips()+" аним."+(result.unpainted()?" · Без PNG":"");
        }catch(IOException ex){message="Не удалось прочитать .bbmodel.";}
        catch(IllegalArgumentException ex){message=ex.getMessage();}
    }
    private void pick(int cell){
        var b=ClientHubReactorMotionModel.point(cell,asset);
        if(corner==null){corner=b;message="Укажи второй угол. Для одного блока нажми его ещё раз.";return;}
        Vec a=corner;
        var cells=new ArrayList<Integer>();var used=scene.cells();
        for(int index:asset.cells()) {
            if(used.get(index))continue;
            var p=ClientHubReactorMotionModel.point(index,asset);
            if((p.x()-a.x())*(p.x()-b.x())<=0 && (p.y()-a.y())*(p.y()-b.y())<=0 && (p.z()-a.z())*(p.z()-b.z())<=0)
                cells.add(index);
        }
        int i=scene.parts().size();
        var next=scene.change(i,new Part("Деталь "+(i+1),-1,a.mix(b,.5f),ZERO,cells));
        remember();scene=next;select(i);
        message="В детали "+cells.size()+" бл. · только визуальная модель";
    }
    private void splitCube(){
        var boxes=new ArrayList<>(scene.cubes());
        var b=boxes.get(picked);
        int i=scene.parts().size();
        var part=new Part("Куб "+(picked+1),b.part(),b.from().mix(b.to(),.5f),ZERO,List.of());
        boxes.set(picked,new Cube(i,b.from(),b.to(),b.pivot(),b.rotation(),b.color(),b.faces()));
        var list=new ArrayList<>(scene.parts());list.add(part);
        var next=new HubReactorMotion(list,boxes,scene.skins(),scene.clips(),scene.active(),scene.start(),scene.cues());
        remember();scene=next;select(i);
    }
    private void clearScene(){
        remember();scene=EMPTY;renderer.prepare(scene);ms=0;gizmo.reset();select(-1);
    }
    private void removeBranch(){
        var next=scene.without(selected);
        if(asset.mounted() && !next.cells().equals(scene.cells()))
            throw new IllegalArgumentException("Для удаления блоков сначала разбери площадку.");
        remember();scene=next;renderer.prepare(scene);gizmo.fit(scene);ms=0;
        select(Math.min(selected,scene.parts().size()-1));
    }
    private void configure(boolean add){
        var name=fields.get(0).getValue().strip();
        int length=Math.round(parse(fields.get(1))*1000);
        int start=Integer.parseInt(fields.get(2).getValue());
        String partName=fields.get(3).getValue().strip();
        int parentIndex=Integer.parseInt(fields.get(4).getValue())-1;
        var p=current();var clip=scene.clip();
        var next=scene.change(selected,new Part(partName,parentIndex,p.pivot(),p.base(),p.cells()));
        if(add){
            var list=new ArrayList<>(scene.clips());
            list.add(new Clip(name,length,clip.loop(),List.of()));
            next=new HubReactorMotion(next.parts(),next.cubes(),next.skins(),list,list.size()-1,start,next.cues());
        }else next=next.update(new Clip(name,length,clip.loop(),clip.keys())).choose(scene.active(),start);
        remember();scene=next;ms=add?0:Math.min(length,ms);show(View.EDIT);
    }
    private void toggleLoop(){
        var c=scene.clip();remember();scene=scene.update(new Clip(c.name(),c.length(),!c.loop(),c.keys()));
        show(View.EDIT);
    }
    private static float parse(EditBox field){
        float v=Float.parseFloat(field.getValue().replace(',','.'));
        if(!Float.isFinite(v))throw new NumberFormatException();
        return v;
    }
    private boolean validFields(){
        if(view!=View.EDIT || fields.isEmpty())return true;
        try{
            for(var f:fields){
                float v=parse(f);
                if(v<(pivot?-128:track.min) || v>(pivot?128:track.max))return false;
            }
            return true;
        }catch(NumberFormatException ex){return false;}
    }
    private void changed(int index){
        if(syncing)return;
        stop();
        if(!validFields()){message="Проверь числовые поля.";return;}
        try{
            var old=value();
            Vec next=old.set(index,parse(fields.get(index)));
            if(!old.equals(next)){remember();property(next);}
        }catch(IllegalArgumentException ex){message=ex.getMessage();}
    }
    private static String num(float v){
        return java.math.BigDecimal.valueOf(Math.round((double)v*1000),3).stripTrailingZeros().toPlainString();
    }
    private void sync(){
        if(view!=View.EDIT || asset==null || fields.size()!=3 || selected<0)return;
        var key=scene.clip().exact(selected,track,ms);
        if(key!=null)ease=key.ease();
        syncing=true;
        var v=value();
        for(int i=0;i<3;i++)fields.get(i).setValue(num(v.at(i)));
        syncing=false;
    }
    private EditBox field(int x,int y,int width,int h,String label,String initial,int max){
        var f=new EditBox(font,x,y,width,h,Component.literal(label));
        f.setMaxLength(max);f.setValue(initial);f.setTextColor(TEXT);f.setBordered(true);
        fields.add(f);return addRenderableWidget(f);
    }
    private void safe(Runnable action){
        try{action.run();}
        catch(NumberFormatException ex){message="Проверь числовые поля.";}
        catch(IllegalArgumentException ex){message=ex.getMessage();}
    }

    @Override protected void init(){
        fields.clear();drag=0;save=undo=play=key=del=curve=null;
        int w=Math.min(724,width-8),h=Math.min(410,height-6);
        l=(width-w)/2+7;r=l+w-14;head=(height-h)/2+5;
        bh=h<280?16:19;top=head+bh+5;footer=head+h-bh-12;
        timeline=footer-(h<280?56:72);
        split=r-Math.min(210,(r-l)*43/100);
        row=(timeline-top)/7;rail=l+53;
        if(waitUntil!=0)return;
        button(l,footer,53,view==View.SEQUENCE?"Отмена":"Назад",this::onClose);
        if(asset==null)return;
        if(view==View.SEQUENCE){sequence.layout();return;}
        if(view==View.EXIT || view==View.CLEAR || view==View.REMOVE){
            button(r-118,footer,118,view==View.EXIT?"Не сохранять":view==View.REMOVE?"Удалить ветку":"Очистить",()->{
                if(view==View.EXIT)minecraft.setScreen(parent);else if(view==View.REMOVE)removeBranch();else clearScene();
            }).color=0xff952d49;return;
        }
        if(view==View.FILES || view==View.PARTS){listing();return;}
        if(view==View.CONFIG){settings();return;}
        gizmo.x=l;gizmo.y=top;gizmo.w=split-l-5;gizmo.h=timeline-top-4;
        if(view==View.PICK){
            gizmo.w=r-l;gizmo.h=footer-top-5;
            button(r-79,head,79,"Снять угол",()->{corner=null;message="";});return;
        }
        save=button(r-78,footer,78,"Сохранить",this::save);save.color=BLUE;
        undo=button(r-135,footer,54,"Откат",this::undo);
        button(r-80,head,80,".bbmodel",this::browse).tip("Открыть папку импорта. Можно перетащить файл в студию.");
        button(r-156,head,73,"+ Деталь",()->show(View.PICK)).enable(!asset.mounted()).tip("Выделить два угла на чертеже до монтажа. Эти блоки будут только визуальными.");
        button(r-201,head,42,"Вид",()->{gizmo.fit(scene);clean=false;}).tip("Вернуть камеру");
        button(r-244,head,40,clean?"Оси":"Чисто",()->{clean=!clean;rebuildWidgets();}).tip("Показать или скрыть Gizmo");
        int sw=r-split,third=sw/3,half=sw/2;
        if(!scene.empty()){
            var scenario=button(l+74,timeline,Math.min(83,(r-l)/4),"Сценарий",()->{
                sequence=new Sequencer();show(View.SEQUENCE);
            });
            scenario.color=scene.cues().isEmpty()?0xff165471:0xff137373;
            scenario.tip("Порядок сцен и пороги общего прогресса Normal и Expert");
            button(split,top,18,"‹",()->select(Math.floorMod(selected-1,scene.parts().size())));
            button(split+20,top,sw-40,(selected+1)+" · "+current().name(),()->show(View.PARTS)).tip("Выбрать деталь");
            button(r-18,top,18,"›",()->select((selected+1)%scene.parts().size()));
            for(int i=0;i<3;i++){
                int n=i;var ch=Track.values()[i];int x=split+i*third;
                var b=button(x,top+row,third-2,ch.title,()->channel(ch,false));
                if(!pivot && ch==track)b.color=BLUE;
                var field=field(x,top+row*2+9,third-2,Math.max(12,Math.min(bh,row-10)),"XYZ".substring(i,i+1),"",11);
                field.setResponder(v->changed(n));
            }
            var p=button(split,top+row*3+2,half-2,"Ось вращ.",()->channel(track,!pivot));
            if(pivot)p.color=BLUE;
            curve=button(split+half,top+row*3+2,sw-half,"Линейно",this::cycleEase);
            curve.tip("Переход от выбранного ключа к следующему");
            key=button(split,top+row*4+2,half-2,"+ Ключ",()->changeKey(false));
            del=button(split+half,top+row*4+2,sw-half,"− Ключ",()->changeKey(true));
            button(split,top+row*5+1,half-2,"Настройки",()->show(View.CONFIG));
            button(split+half,top+row*5+1,sw-half,scene.clip().loop()?"По кругу":"Один раз",this::toggleLoop);
            button(split,top+row*6,half-2,"Отделить",this::splitCube).enable(picked>=0).tip("Щёлкни по кубу модели и отдели его в новую дочернюю деталь");
            button(split+half,top+row*6,sw-half,"Очистить",()->show(View.CLEAR)).enable(!asset.mounted()||scene.cells().isEmpty());
            sync();
        }
        button(l,timeline,24,"|‹",()->seek(0));
        play=button(l+26,timeline,45,"Пуск",this::toggle);
        int b=r-Math.min(175,(r-l)*43/100);
        button(b,timeline,18,"‹",()->changeClip(-1)).enable(scene.clips().size()>1);
        button(b+20,timeline,r-b-40,scene.clip().name(),()->show(View.CONFIG)).enable(!scene.empty());
        button(r-18,timeline,18,"›",()->changeClip(1)).enable(scene.clips().size()>1);
    }

    private final String[] configLabels={"Название сцены","Длина, с","Старт, %","Название детали","Родитель, №"};
    private void settings(){
        button(r-96,head,96,"Удалить деталь",()->show(View.REMOVE)).color=0xff802844;
        int step=(footer-top-20)/6,mid=(l+r)/2;
        String[] data={scene.clip().name(),num(scene.clip().length()/1000f),""+scene.start(),current().name(),""+(current().parent()+1)};
        for(int i=0;i<5;i++)field(mid,top+step*(i+1),r-mid-5,bh,configLabels[i],data[i],48);
        if(!scene.cues().isEmpty())fields.get(2).setEditable(false);
        button(r-94,footer,94,"Применить",()->configure(false)).color=BLUE;
        button(r-204,footer,107,"+ Новая сцена",()->configure(true)).tip("Новый набор ключей для той же геометрии");
    }
    private void listing(){
        boolean list=view==View.FILES;
        if(list){
            button(r-79,head,79,"Обновить",this::browse);
            button(r-166,head,84,"Папка",()->{
                try{Util.getPlatform().openFile(folder().toFile());}catch(IOException ex){message="Нет доступа к папке.";}
            });
        }
        int total=list?files.size():scene.parts().size();
        int n=(footer-top-25)/(bh+3);
        for(int i=0;i<n && page*n+i<total;i++){
            int index=page*n+i;
            String name;
            if(list)name=files.get(index).getFileName().toString();
            else{
                var p=scene.parts().get(index);
                name=(index+1)+"   "+p.name()+(p.parent()<0?"":"    ·    родитель "+(p.parent()+1))+
                        (p.cells().isEmpty()?"":"    ·    "+p.cells().size()+" бл.");
            }
            button(l,top+23+i*(bh+3),r-l,name,()->{if(list)importFile(files.get(index));else select(index);});
        }
        button(r-53,footer,25,"‹",()->{page--;rebuildWidgets();}).enable(page>0);
        button(r-25,footer,25,"›",()->{page++;rebuildWidgets();}).enable((page+1)*n<total);
    }
    private void label(GuiGraphics g,String text,int x,int y,int width,int color){
        if(width<1 || text==null || text.isEmpty())return;
        var s=Component.literal(text).withStyle(ClientHubTabFonts.body());
        float scale=Math.min(1,(float)width/Math.max(1,font.width(s)));
        var pose=g.pose();pose.pushPose();pose.translate(x,y+(1-scale)*4,230);pose.scale(scale,scale,1);
        g.drawString(font,s,0,0,color,false);pose.popPose();
    }
    private int line(){return (footer-timeline-bh-4)/3;}
    private String seconds(int t){return String.format(Locale.ROOT,"%.2f",t*.001);}
    private void timeline(GuiGraphics g){
        var clip=scene.clip();
        int edge=r-5,step=line();
        int tx=l+78+(scene.empty()?0:Math.min(83,(r-l)/4));
        label(g,seconds(ms)+" / "+seconds(clip.length())+" с",tx,timeline+bh/2-4,
                r-Math.min(175,(r-l)*43/100)-tx-4,CYAN);
        int y=timeline+bh+2;
        for(var type:Track.values()){
            int u=y+step*type.ordinal();
            boolean hot=type==track&&!pivot;
            label(g,type.title,l+1,u+step/2-4,rail-l-5,hot?CYAN:MUTED);
            g.fill(rail,u,edge,u+step-1,hot?0xff113456:0xff11243d);
            for(int j=0;j<=10;j++){
                int x=rail+(edge-rail)*j/10;g.fill(x,u,x+1,u+step-1,LINE);
            }
        }
        int x=rail+Math.round((edge-rail)*(float)ms/clip.length());
        g.fill(x,y,x+1,y+step*3,GOLD);
        for(var k:clip.keys())if(k.part()==selected){
            int px=rail+Math.round((edge-rail)*(float)k.ms()/clip.length());
            int py=y+step*k.track().ordinal()+step/2;
            int color=k.ms()==ms && k.track()==track?GOLD:k.track()==track?CYAN:MUTED;
            for(int j=-3;j<=3;j++)g.fill(px-3+Math.abs(j),py+j,px+4-Math.abs(j),py+j+1,color);
        }
    }
    @Override public void render(GuiGraphics g,int mx,int my,float dt){
        renderBackground(g);
        box(g,l-6,head-4,r-l+12,footer-head+bh+9,LINE);
        box(g,l-5,head-3,r-l+10,footer-head+bh+7,0xff081324);
        String title=switch(view){
            case EDIT->"Анимация  /  "+card.name();case PARTS->"Детали";case CONFIG->"Настройки сцены";
            case SEQUENCE->"Сценарий  /  "+card.name();
            case FILES->"Импорт .bbmodel";case PICK->"Новая деталь";case CLEAR->"Очистить сцену";case EXIT->"Несохранённые изменения";case REMOVE->"Удаление детали";
        };
        label(g,title,l,head+bh/2-4,r-l-(view==View.EDIT?248:view==View.FILES?170:view==View.SEQUENCE?94:102),TEXT);
        if(waitUntil!=0){label(g,"Ждём ответ хаба…",l+10,top+25,r-l-20,CYAN);return;}
        if(asset==null){label(g,message,l+10,top+20,r-l-20,GOLD);super.render(g,mx,my,dt);return;}
        String hint="";
        int span=r-l-62;
        if(view==View.SEQUENCE){
            sequence.draw(g);span-=Math.min(168,(r-l)/2);
            hint="Изменения попадут в черновик";
        }else if(view==View.EDIT || view==View.PICK){
            boolean picking=view==View.PICK;
            if(playing){
                long clock=Util.getMillis()-playStart;ms=scene.clip().at(clock);
                if(!scene.clip().loop() && clock>=scene.clip().length())stop();
                sync();
            }
            gizmo.draw(g,renderer,scene,ms,selected,track,pivot,picking,corner,clean);
            if(picking){
                hint="ЛКМ по первому углу детали · ПКМ вращает вид";
            } else {
                if(selected<0){
                    label(g,"Перетащи .bbmodel",split+4,top+row,r-split-8,CYAN);
                    label(g,"или выбери файл в папке",split+4,top+row+14,r-split-8,TEXT);
                    label(g,"кнопкой «.bbmodel».",split+4,top+row+28,r-split-8,TEXT);
                    if(asset.mounted())label(g,"Для выделения блоков разбери площадку.",split,top+row*4,r-split,GOLD);
                    else {
                        label(g,"Для детали из блоков",split+4,top+row*4,r-split-8,CYAN);
                        label(g,"нажми «+ Деталь» и отметь",split+4,top+row*4+14,r-split-8,TEXT);
                        label(g,"два угла на чертеже.",split+4,top+row*4+28,r-split-8,TEXT);
                    }
                }else {
                    for(int i=0;i<3;i++)label(g,"XYZ".substring(i,i+1)+(pivot?" · ось":track==Track.ROTATION?" °":""),fields.get(i).getX(),top+row*2-1,fields.get(i).getWidth(),MUTED);
                    boolean exists=scene.clip().exact(selected,track,ms)!=null;
                    curve.active=!pivot;curve.setMessage(Component.literal(ease.title));
                    key.active=!pivot && !exists;del.active=!pivot && exists;
                }
                timeline(g);play.setMessage(Component.literal(playing?"Пауза":"Пуск"));
                undo.active=!history.isEmpty();save.active=saved!=scene && validFields();
                span-=136;
                if(selected>=0 && !clean)label(g,(pivot?"Центр вращения":track.title)+"   ·   "+
                        (scene.cues().isEmpty()?scene.start()+"%":"Сценарий · "+scene.cues().size()+" шаг."),l+5,top+5,split-l-14,CYAN);
                hint=scene==saved?"ПКМ — поворот · колёсико — масштаб · Shift + ПКМ — сдвиг":"Черновик  ·  "+scene.parts().size()+" дет.  ·  "+scene.clip().keys().size()+" ключ.";
            }
        }else if(view==View.CONFIG){
            int mid=(l+r)/2;
            label(g,"Родитель — номер предыдущей детали. 0 — корень.",l,top+2,r-l,MUTED);
            for(int i=0;i<5;i++)label(g,i==2 && !scene.cues().isEmpty()?"Старт задаёт сценарий":configLabels[i],l+6,fields.get(i).getY()+bh/2-4,mid-l-10,TEXT);
            span-=207;
        }else if(view==View.EXIT || view==View.CLEAR || view==View.REMOVE){
            String prompt=view==View.EXIT?"Выйти без сохранения черновика?":view==View.REMOVE?
                    "Удалить «"+current().name()+"», вложенные детали и их ключи во всех сценах?":"Убрать модели и все ключи из черновика?";
            label(g,prompt,l+12,(top+footer)/2,r-l-24,GOLD);span-=120;
        }else{
            label(g,view==View.FILES?"config/cointcoregto/models  ·  перетащи файл сюда или выбери из списка":"Номер  /  имя детали",l,top+5,r-l,MUTED);
            span-=56;
        }
        label(g,message.isEmpty()?hint:message,l+59,footer+bh/2-4,span,message.isEmpty()?MUTED:GOLD);
        if(!message.isEmpty() && my>=footer && mx>=l+55 && mx<=l+59+span)
            setTooltipForNextRenderPass(Component.literal(message));
        super.render(g,mx,my,dt);
    }
    private void seek(int target){
        stop();ms=Mth.clamp(target,0,scene.clip().length());sync();
    }
    private void scrub(double x){
        int span=r-5-rail;
        int target=(int)Math.round((x-rail)*scene.clip().length()/span);
        double best=5;
        for(var k:scene.clip().keys())if(k.part()==selected && k.track()==track){
            double d=Math.abs(rail+(double)k.ms()*span/scene.clip().length()-x);
            if(d<best){best=d;target=k.ms();}
        }
        seek(target);
    }
    @Override public boolean mouseClicked(double x,double y,int button){
        if(waitUntil!=0)return true;
        if(view==View.SEQUENCE && button==0 && sequence.click(x,y))return true;
        if(asset!=null && (view==View.EDIT || view==View.PICK || view==View.SEQUENCE)){
            if(gizmo.inside(x,y)){
                setFocused(null);
                if(button==1||button==2){drag=button==2||hasShiftDown()?4:1;return true;}
                if(button!=0)return false;
                if(view==View.SEQUENCE){drag=1;return true;}
                if(view==View.PICK){
                    int cell=gizmo.pick(x,y,scene,true);
                    if(cell>=0)safe(()->pick(cell));else message="Выбери свободный блок чертежа.";
                    return true;
                }
                if(!clean && selected>=0 && gizmo.grab(x,y,value())){
                    stop();remember();drag=3;return true;
                }
                int result=gizmo.pick(x,y,scene,false);
                if(result>=0){
                    int cube=result>=PARTS?result-PARTS:-1;
                    select(cube<0?result:scene.cubes().get(cube).part());picked=cube;
                    rebuildWidgets();
                }else drag=1;
                return true;
            }
            if(view==View.EDIT && button==0 && y>=timeline+bh+2 && y<footer){
                int channel=Mth.clamp((int)(y-timeline-bh-2)/line(),0,2);
                channel(Track.values()[channel],false);
                if(x>=rail-3){drag=2;scrub(x);}
                return true;
            }
        }
        boolean handled=super.mouseClicked(x,y,button);
        if(getFocused() instanceof EditBox)stop();
        return handled;
    }
    @Override public boolean mouseDragged(double x,double y,int button,double dx,double dy){
        if(drag==1){gizmo.yaw+=dx*.016f;gizmo.pitch=Mth.clamp(gizmo.pitch+(float)dy*.016f,-1.54f,1.54f);}
        else if(drag==4){gizmo.panX+=dx;gizmo.panY+=dy;}
        else if(drag==2)scrub(x);
        else if(drag==5||drag==6)sequence.scrub(x);
        else if(drag==3)safe(()->{property(gizmo.drag(x,y,pivot?-128:track.min,pivot?128:track.max,hasShiftDown()));sync();});
        else return super.mouseDragged(x,y,button,dx,dy);
        return true;
    }
    @Override public boolean mouseReleased(double x,double y,int button){
        drag=0;if(gizmo!=null)gizmo.axis=-1;
        return super.mouseReleased(x,y,button);
    }
    @Override public boolean mouseScrolled(double x,double y,double delta){
        if(view==View.SEQUENCE && x>=split && delta!=0){sequence.scroll(delta>0?-1:1);return true;}
        if(gizmo!=null && (view==View.EDIT||view==View.PICK||view==View.SEQUENCE) && gizmo.inside(x,y)){
            gizmo.zoom=Mth.clamp(gizmo.zoom*(delta>0?1.13f:1/1.13f),.08f,30f);return true;
        }
        return super.mouseScrolled(x,y,delta);
    }
    @Override public boolean keyPressed(int code,int scan,int mods){
        if(view==View.SEQUENCE && code==GLFW.GLFW_KEY_SPACE && !(getFocused() instanceof EditBox)){
            safe(sequence::toggle);return true;
        }
        if(asset!=null && waitUntil==0 && view==View.EDIT){
            if(code==GLFW.GLFW_KEY_Z && hasControlDown()){undo();return true;}
            if(!(getFocused() instanceof EditBox)){
                if(code==GLFW.GLFW_KEY_SPACE){toggle();return true;}
                if(code==GLFW.GLFW_KEY_LEFT||code==GLFW.GLFW_KEY_RIGHT){
                    seek(ms+(code==GLFW.GLFW_KEY_LEFT?-1:1)*(hasShiftDown()?1:50));return true;
                }
            }
        }
        return super.keyPressed(code,scan,mods);
    }
    /** Separate draft so testing delivery percentages cannot change the site or the normal clip editor. */
    private final class Sequencer {
        private HubReactorMotion draft=scene;
        private int index=0,offset,visible,first,percent,elapsed,total,listY,propertyY,stageY,timeY,edge;
        private boolean running;
        private long since;
        private Button run,apply;
        private String initialPercent,initialBlend;

        Sequencer(){focus(0);}
        private List<Cue> steps(){return draft.cues();}
        private Cue currentStep(){return steps().get(index);}
        private void preview(int value){
            int next=HubReactorSequence.phase(draft,value*100);
            if(next!=first)restart();
            percent=value;first=next;total=HubReactorSequence.duration(draft,next);
        }
        private void focus(int i){
            index=i;running=false;elapsed=0;
            preview(steps().isEmpty()?scene.start():currentStep().percent());
            for(int j=first;j<index;j++)elapsed+=draft.clips().get(steps().get(j).clip()).length()+steps().get(j+1).blendMs();
            message="";
        }
        private void selectStep(int i){
            checkInputs();focus(i);rebuildWidgets();
        }
        private void changed(List<Cue> next,int i){
            draft=draft.schedule(next);
            focus(i);rebuildWidgets();
        }
        private void add(boolean all){
            checkInputs();
            var list=new ArrayList<>(steps());
            if(all){
                for(int i=0;i<draft.clips().size();i++)list.add(new Cue(draft.start(),i,i==0?0:350));
                changed(list,0);
            }else{
                int pos=list.isEmpty()?0:index+1;
                list.add(pos,list.isEmpty()?new Cue(scene.start(),scene.active(),0):
                        new Cue(currentStep().percent(),(currentStep().clip()+1)%draft.clips().size(),350));
                changed(list,pos);
            }
        }
        private void remove(){
            checkInputs();
            var list=new ArrayList<>(steps());list.remove(index);
            changed(list,Math.max(0,Math.min(index,list.size()-1)));
        }
        private void shift(int delta) {
            checkInputs();
            var list=new ArrayList<>(steps());
            java.util.Collections.swap(list,index,index+delta);
            changed(list,index+delta);
        }
        private void cycle(int delta) {
            checkInputs();
            var c=currentStep();
            var list=new ArrayList<>(steps());
            list.set(index,new Cue(c.percent(),Math.floorMod(c.clip()+delta,draft.clips().size()),c.blendMs()));
            changed(list,index);
        }
        private boolean pending(){
            return !steps().isEmpty() && (!fields.get(0).getValue().equals(initialPercent) || !fields.get(1).getValue().equals(initialBlend));
        }
        private void checkInputs(){
            if(pending())throw new IllegalArgumentException("Сначала нажми «Задать».");
        }
        private void commitFields(){
            if(!pending())return;
            int value=Integer.parseInt(fields.get(0).getValue());
            int blend=Math.round(parse(fields.get(1))*1000);
            var list=new ArrayList<>(steps());
            Cue next=new Cue(value,currentStep().clip(),blend);
            list.set(index,next);
            list.sort(java.util.Comparator.comparingInt(Cue::percent));
            int pos=0;
            while(list.get(pos)!=next)pos++;
            changed(list,pos);
        }
        private void finish(boolean edit){
            commitFields();
            int clip=edit?currentStep().clip():scene.active();
            if(!draft.cues().equals(scene.cues()) || clip!=scene.active()){
                remember();scene=draft.choose(clip,scene.start());ms=0;
            }
            sequence=null;show(View.EDIT);
        }
        private void restart(){
            elapsed=0;since=Util.getMillis();
        }
        private void toggle(){
            if(first<0)return;
            if(!running){
                if(elapsed>=total)elapsed=0;
                since=Util.getMillis()-elapsed;
            }
            running=!running;
        }
        private void scroll(int delta){
            offset=Mth.clamp(offset+delta,0,Math.max(0,steps().size()-visible));
        }
        void layout(){
            split=r-Math.min(250,(r-l)*48/100);
            int sw=r-split;
            edge=split-7;
            timeY=footer-16;
            stageY=timeY-27;
            int controls=stageY-bh-17;
            gizmo.x=l;gizmo.y=top;gizmo.w=edge-l;gizmo.h=controls-top-4;
            int fw=Math.min(80,(r-l)/4-3);
            button(r-fw,footer,fw,"Готово",()->finish(false)).color=BLUE;
            button(r-2*fw-4,footer,fw,"К ключам",()->finish(true)).enable(!steps().isEmpty()).tip("Перейти к выбранной сцене в редакторе");
            button(r-90,head,90,"Сбросить вид",()->gizmo.fit(draft));
            button(l,controls,24,"|‹",this::restart);
            run=button(l+26,controls,Math.min(54,(edge-l)/3),"Пуск",this::toggle);
            listY=top+bh+7;
            int last=footer-bh-7;
            propertyY=last-bh-15;
            int bottom=propertyY-bh-4;
            visible=Math.max(1,(bottom-listY-4)/(bh+3));
            offset=Mth.clamp(offset,Math.max(0,index-visible+1),Math.min(index,Math.max(0,steps().size()-visible)));
            int third=sw/3;
            button(split,top,third-2,"+ Шаг",()->add(false)).enable(steps().size()<HubReactorSequence.LIMIT)
                    .tip("Добавить после выбранного шага");
            button(split+third,top,third-2,"Из сцен",()->add(true)).enable(steps().isEmpty())
                    .tip("Добавить все сцены по порядку с одним порогом");
            button(split+2*third,top,sw-2*third,"− Шаг",this::remove).enable(!steps().isEmpty())
                    .tip("Убрать из сценария. Ключи и модель сохранятся.");
            if(steps().isEmpty())return;
            var c=currentStep();
            int size=steps().size();
            int unit=sw/4;
            button(split,bottom,unit-2,"Выше",()->shift(-1)).enable(index>0 && steps().get(index-1).percent()==c.percent());
            button(split+unit,bottom,unit-2,"Ниже",()->shift(1)).enable(index+1<size && steps().get(index+1).percent()==c.percent());
            button(split+unit*2,bottom,unit-2,"‹ Сцена",()->cycle(-1)).enable(draft.clips().size()>1);
            button(split+unit*3,bottom,sw-unit*3,"Сцена ›",()->cycle(1)).enable(draft.clips().size()>1);
            initialPercent=""+c.percent();initialBlend=num(c.blendMs()/1000f);
            field(split,last,third-3,bh,"Порог, %",initialPercent,3);
            field(split+third,last,third-3,bh,"Переход, с",initialBlend,6);
            apply=button(split+third*2,last,sw-third*2,"Задать",this::commitFields).enable(false);
            apply.color=BLUE;
            for(var f:fields)f.setResponder(s->{apply.active=pending();message="";});
            apply.tip("Переход действует между шагами одного порога");
        }
        boolean click(double x,double y){
            if(x>=split && x<=r && y>=listY && y<listY+visible*(bh+3)){
                int i=offset+(int)(y-listY)/(bh+3);
                if(i<steps().size())safe(()->selectStep(i));
                return true;
            }
            if(x>=l-2 && x<=edge+2 && (Math.abs(y-stageY)<7 || Math.abs(y-timeY)<7)){
                drag=Math.abs(y-stageY)<7?5:6;
                setFocused(null);scrub(x);return true;
            }
            return false;
        }
        private int pixel(int value,int max){
            return l+(int)Math.round((double)value*(edge-l-1)/Math.max(1,max));
        }
        private void scrub(double x){
            double t=Mth.clamp((x-l)/(edge-l-1),0,1);
            if(drag==5)preview((int)Math.round(t*100));
            else {running=false;elapsed=(int)Math.round(t*total);}
        }
        private void bar(GuiGraphics g,int y,int value,int max,int color,String caption){
            int pos=pixel(value,max);
            label(g,caption,l,y-12,edge-l,TEXT);
            g.fill(l,y,edge,y+3,LINE);g.fill(l,y,pos,y+3,color);
            g.fill(pos-1,y-2,pos+2,y+5,0xffffffff);
        }
        void draw(GuiGraphics g){
            if(running)elapsed=(int)Math.min(Integer.MAX_VALUE,Util.getMillis()-since);
            var frame=first<0?null:HubReactorSequence.sample(draft,first,elapsed);
            if(frame!=null){
                elapsed=frame.cursor();
                if(frame.ended())running=false;
            }
            gizmo.draw(g,renderer,draft,frame,-1,Track.POSITION,false,false,null,true);
            int playX=run.getX()+run.getWidth()+5;
            run.active=first>=0;run.setMessage(Component.literal(running?"Пауза":"Пуск"));
            String now=frame==null?"До старта":(frame.from()>=0?"Переход  →  ":"")+draft.clips().get(frame.clip()).name();
            label(g,now,playX,run.getY()+bh/2-4,edge-playX,first<0?MUTED:CYAN);
            bar(g,stageY,percent,100,CYAN,"Прогресс стройки    "+percent+"%");
            bar(g,timeY,elapsed,total,GOLD,"Время    "+seconds(elapsed)+" / "+seconds(total)+" с");
            int t=0;
            if(steps().isEmpty()){
                int x=pixel(scene.start(),100);
                g.fill(x,stageY-1,x+1,stageY+4,GOLD);
                label(g,"Одна сцена  ·  "+scene.start()+"%",split+5,listY+6,r-split-10,CYAN);
                label(g,"«+ Шаг» добавит текущую сцену.",split+5,listY+25,r-split-10,TEXT);
                label(g,"«Из сцен» соберёт всю цепочку.",split+5,listY+39,r-split-10,TEXT);
                label(g,"При одинаковом пороге шаги",split+5,listY+62,r-split-10,MUTED);
                label(g,"идут сверху вниз.",split+5,listY+75,r-split-10,MUTED);
                return;
            }
            for(int i=0;i<steps().size();i++){
                var c=steps().get(i);
                var clip=draft.clips().get(c.clip());
                boolean group=HubReactorSequence.first(draft,i);
                boolean last=i+1==steps().size() || HubReactorSequence.first(draft,i+1);
                if(group){
                    int x=pixel(c.percent(),100);g.fill(x,stageY-1,x+1,stageY+4,GOLD);
                }
                if(first>=0 && c.percent()==steps().get(first).percent()){
                    int x=pixel(t,total);
                    if(!group){
                        t+=c.blendMs();g.fill(x,timeY,Math.max(x+1,pixel(t,total)),timeY+3,CYAN);
                    }
                    t+=clip.length();
                }
                if(i<offset || i>=offset+visible)continue;
                int y=listY+(i-offset)*(bh+3);
                int mid=y+bh/2-4;
                boolean selected=i==index;
                boolean live=frame!=null && frame.step()==i;
                box(g,split,y,r-split,bh,selected?0xff224377:0xff11243d);
                if(live)g.fill(split,y+1,split+2,y+bh-1,CYAN);
                int a=split+Math.min(43,(r-split)/4),b=r-Math.min(60,(r-split)/4);
                label(g,group||i==offset?c.percent()+"%":"↳",split+6,mid,a-split-9,group?GOLD:MUTED);
                label(g,(i+1)+" · "+clip.name(),a,mid,b-a-3,live?CYAN:TEXT);
                label(g,last && clip.loop()?"По кругу":num(clip.length()/1000f)+" с",b,mid,r-b-3,live?CYAN:MUTED);
            }
            if(steps().size()>visible){
                int height=visible*(bh+3);
                int y=listY+height*offset/steps().size();
                g.fill(r-2,y,r,y+height*visible/steps().size(),MUTED);
            }
            int detailY=propertyY-bh-50;
            if(detailY>=listY+steps().size()*(bh+3)+6){
                var c=currentStep();
                var clip=draft.clips().get(c.clip());
                boolean last=index+1==steps().size() || HubReactorSequence.first(draft,index+1);
                String mode=last?(clip.loop()?"Повтор по кругу":"Стоп на последнем кадре"):"Один раз  →  "+draft.clips().get(steps().get(index+1).clip()).name();
                box(g,split,detailY,r-split,40,0xff0f233e);
                label(g,clip.name()+"   ·   "+num(clip.length()/1000f)+" с",split+6,detailY+6,r-split-12,TEXT);
                label(g,mode,split+6,detailY+19,r-split-12,CYAN);
                String info=HubReactorSequence.first(draft,index)?"Начало этапа при "+c.percent()+"%":"Переход от предыдущего шага   "+num(c.blendMs()/1000f)+" с";
                label(g,info,split+6,detailY+30,r-split-12,MUTED);
            }
            int third=(r-split)/3;
            label(g,"Порог, %",split,propertyY+bh+3,third-3,MUTED);
            label(g,"Переход, с",split+third,propertyY+bh+3,third-3,MUTED);
            label(g,"Шаг "+(index+1)+" / "+steps().size(),split+2*third,propertyY+bh+3,third-2,CYAN);
        }
    }

    private Button button(int x,int y,int w,String text,Runnable action){
        return addRenderableWidget(new Button(x,y,w,bh,text,action));
    }
    private final class Button extends AbstractButton{
        private final Runnable action;
        int color=0xff183253;
        Button(int x,int y,int w,int h,String text,Runnable action){super(x,y,w,h,Component.literal(text));this.action=action;}
        Button enable(boolean enabled){active=enabled;return this;}
        void tip(String text){setTooltip(Tooltip.create(Component.literal(text)));}
        @Override public void onPress(){
            if(active && waitUntil==0 && ClientHubReactorStudio.this.children().contains(this))safe(action);
        }
        @Override protected void updateWidgetNarration(NarrationElementOutput output){defaultButtonNarrationText(output);}
        @Override protected void renderWidget(GuiGraphics g,int x,int y,float dt){
            box(g,getX(),getY(),getWidth(),getHeight(),active?color:0xff112138);
            if(active && isHoveredOrFocused())box(g,getX(),getY(),getWidth(),getHeight(),0x25ffffff);
            int len=font.width(getMessage().copy().withStyle(ClientHubTabFonts.body()));
            label(g,getMessage().getString(),getX()+Math.max(2,(getWidth()-len)/2),getY()+getHeight()/2-4,getWidth()-4,active?TEXT:0xff7792b0);
        }
    }
}
