package Crazer.cubeofinterest.cointcoregto.industry;

import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Objects;

import static Crazer.cubeofinterest.cointcoregto.client.TravelUi.*;

/** Local imports are staged until the operator explicitly applies the displayed file.
 * Restores send only a row number and revision. The server retrieves the actual snapshot. */
final class StructureArchiveScreen extends Screen {
    private static final DateTimeFormatter DATE=DateTimeFormatter.ofPattern("dd.MM.yy HH:mm")
            .withZone(ZoneId.of("Europe/Moscow"));
    private static final int CYAN=0xff63e6ff;
    private final Screen parent;
    private final String id;
    private final long revision;
    private final StructureForm current;
    private final boolean custom;
    private List<StructureVersion.Row> history=List.of();
    private List<Path> files=List.of();
    private int x,y,w,h,l,r,bottom,pitch,perPage,page,requested=-1;
    private boolean importing;
    private String message="Загрузка истории…";
    private int color=MUTED;
    private Review review;
    private StructureForm.Changes diff;
    private Control prev,next;

    private record Review(String source,StructureForm form,StructureBlueprint file,int index) {}

    StructureArchiveScreen(Screen parent,String id,long revision) {
        super(Component.literal("JSON и история"));
        this.parent=parent;
        this.id=id;
        this.revision=revision;
        this.current=StructureForms.active(id);
        this.custom=CustomWorks.ids().contains(id);
        StructureNetwork.action("history",id,"",revision);
    }

    private boolean stale() { return StructureForms.library().revision()!=revision; }
    private int count() { return importing?files.size():history.size(); }
    private int last() { return Math.max(0,count()-1)/perPage; }
    private Path game() { return minecraft.gameDirectory.toPath(); }
    private void note(String text,int tint) { message=text; color=tint; }
    private String label(StructureForm f) {
        if (f==null) return custom?"Отключено":"Заводская форма";
        return f.name()+"  ·  "+f.width()+" × "+f.height()+" × "+f.depth();
    }
    private static String stamp(StructureVersion.Row row) {
        return row.revision()==0?"Архив":"№"+row.revision()+"   "+DATE.format(Instant.ofEpochMilli(row.time()));
    }
    private static String operation(StructureVersion.Row row) {
        return row.author().isBlank()?row.operation():row.operation()+"  ·  "+row.author();
    }
    private void historyHint() { note("Выбери версию для просмотра и отката  ·  время МСК",MUTED); }

    void receive(StructureNetwork.Update update) {
        if (revision!=update.revision() || stale() || importing || review!=null) return;
        if ("history".equals(update.kind())) {
            var list=StructureLibrary.decode(update.data(),StructureVersion.Index.class);
            if (!id.equals(list.id())) return;
            history=list.rows();
            historyHint();
            page=Math.min(page,last());
        } else {
            var detail=StructureLibrary.decode(update.data(),StructureVersion.Detail.class);
            if (!id.equals(detail.id()) || detail.index()!=requested || requested<0 || requested>=history.size()) return;
            var row=history.get(requested);
            show(new Review(stamp(row)+"  ·  "+operation(row),detail.value().form(),null,requested));
        }
    }

    private void show(Review item) {
        try {
            if (item.form()!=null) StructureScanner.validate(item.form());
            review=item;
            diff=current!=null && item.form()!=null ? item.form().changesFrom(current) : null;
            requested=-1;
            note(Objects.equals(current,item.form())?"Эта форма уже действует.":"Изменится только схема на этом сервере.",GOLD);
            rebuildWidgets();
        } catch (IllegalArgumentException ex) { note(ex.getMessage(),RED); }
    }

    private void load(Path path) {
        try {
            var file=StructureFiles.read(path);
            if (!StructureForms.ids().contains(file.machine()))
                throw new IllegalArgumentException("Неизвестный контроллер в файле.");
            var form=file.forMachine(id);
            String source=file.machine().equals(id) ? path.getFileName().toString() :
                    "Из "+file.machine()+" в "+id;
            show(new Review(source,form,file,-1));
        } catch (IllegalArgumentException ex) { note(ex.getMessage(),RED); }
        catch (IOException | RuntimeException ex) { note("Не удалось прочитать файл. Проверь доступ к JSON.",RED); }
    }

    @Override public void onFilesDrop(List<Path> paths) {
        if (review!=null || stale()) return;
        if (paths.size()!=1) { note("Перетащи один файл .json",RED);return; }
        tab(true);
        load(paths.get(0));
    }

    private void refreshFiles() {
        try {
            files=StructureFiles.list(game());
            note("Выбери файл или перетащи JSON в окно игры.",MUTED);
        } catch (IOException | RuntimeException ex) {
            files=List.of();
            note("Нет доступа к cointcoregto/multiblocks.",RED);
        }
    }

    private void tab(boolean local) {
        requested=-1;
        importing=local;
        page=0;
        if (local) refreshFiles();
        else {
            note("Загрузка истории…",MUTED);
            StructureNetwork.action("history",id,"",revision);
        }
        rebuildWidgets();
    }

    private void export(StructureForm form) {
        try {
            var saved=StructureFiles.export(game(),StructureBlueprint.of(id,form));
            if (importing && review==null) { refreshFiles();page=0; }
            note("Сохранено  ·  "+saved.getFileName(),GREEN);
        } catch (IOException | RuntimeException ex) { note("Не удалось записать JSON в cointcoregto/multiblocks.",RED); }
    }

    private void folder() {
        try { Util.getPlatform().openFile(StructureFiles.folder(game()).toFile()); }
        catch (IOException | RuntimeException ex) { note("Не удалось открыть cointcoregto/multiblocks.",RED); }
    }

    private void confirm() {
        if (stale() || review==null || Objects.equals(current,review.form())) return;
        if (review.file()!=null) StructureNetwork.upload(id,revision,review.file());
        else StructureNetwork.action("restore",id,Integer.toString(review.index()),revision);
        super.onClose();
    }

    private Control button(String text,int left,int top,int width,boolean accent,Runnable action) {
        return addRenderableWidget(new Control(Component.literal(text),left,top,width,accent,action));
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() {
        if (stale()) { StructureNetwork.action("library","","",0); super.onClose(); }
        else if (review!=null) {
            review=null;
            if (importing) refreshFiles(); else historyHint();
            rebuildWidgets();
        } else minecraft.setScreen(parent);
    }

    @Override protected void init() {
        w=Math.min(558,width-10); h=Math.min(review==null?346:252,height-10);
        x=(width-w)/2; y=(height-h)/2; l=x+11; r=x+w-11; bottom=y+h-29;
        button("×",r-21,y+7,21,false,this::onClose);
        button("Папка",r-85,y+7,60,false,this::folder)
                .setTooltip(Tooltip.create(Component.literal("cointcoregto/multiblocks в папке игры")));
        button("Назад",l,bottom,56,false,this::onClose);
        if (review!=null) {
            var form=review.form();
            button("3D-схема",l+61,bottom,70,false,()->minecraft.setScreen(new PalettePreviewScreen(this,form,(char)0)))
                    .active=form!=null;
            button(review.file()!=null?"Импортировать":"Откатить",r-111,bottom,111,true,this::confirm)
                    .active=!Objects.equals(current,form);
            if (review.file()==null) button("Экспорт JSON",r-181,y+7,92,false,()->export(form)).active=form!=null || !custom;
            return;
        }
        int tab=(r-l-4)/2;
        button("История",l,y+36,tab,!importing,()->tab(false));
        button("Импорт JSON",l+tab+4,y+36,tab,importing,()->tab(true));
        int available=bottom-(y+80)-21;
        perPage=Math.max(1,available/31);
        pitch=Math.min(41,available/perPage);
        page=Math.min(page,last());
        prev=button("<",l+63,bottom,19,false,()->page=Math.max(0,page-1));
        next=button(">",l+128,bottom,19,false,()->page=Math.min(last(),page+1));
        var export=button("Экспорт JSON",r-104,bottom,104,true,()->export(current));
        export.active=current!=null || !custom;
        export.setTooltip(Tooltip.create(Component.literal(current!=null?"Сохранить текущую схему":
                custom?"Сначала создай машину или открой сохранённую версию.":"Сохранить ссылку на заводскую схему")));
    }

    private int row(double mx,double my) {
        if (review!=null || mx<l || mx>=r || my<y+80 || my>=y+80+perPage*pitch) return -1;
        int n=(int)(my-y-80)/pitch+page*perPage;
        return n<count()?n:-1;
    }
    @Override public boolean mouseScrolled(double mx,double my,double dy) {
        if (review!=null) return false;
        page=Math.max(0,Math.min(last(),page-(int)Math.signum(dy)));
        return true;
    }
    @Override public boolean mouseClicked(double mx,double my,int key) {
        int n=row(mx,my);
        if (key==0 && n>=0 && !stale()) {
            if (importing) load(files.get(n));
            else {
                requested=n;
                StructureNetwork.action("version",id,Integer.toString(n),revision);
            }
            return true;
        }
        return super.mouseClicked(mx,my,key);
    }
    private void text(GuiGraphics g,String s,int x,int y,int width,int tint) {
        shortened(g,font,Component.literal(s),x,y,width,tint);
    }
    private void drawRows(GuiGraphics g,int hover) {
        text(g,importing?"cointcoregto/multiblocks  ·  нажми «Импорт JSON» для обновления":
                StructureForms.title(id)+"  ·  "+id,l,y+64,r-l,CYAN);
        if (count()==0) text(g,importing?"В папке пока нет файлов .json":"Загрузка…",l+6,y+89,r-l-12,MUTED);
        for (int j=0;j<perPage;j++) {
            int n=page*perPage+j;
            if (n>=count()) break;
            int top=y+80+j*pitch;
            int first=top+(pitch-23)/2;
            boolean live=!importing && n==0;
            g.fill(l,top,r,top+pitch-2,n==hover?0xff21436b:0xff10233b);
            g.fill(l,top,l+2,top+pitch-2,live?GREEN:0xff294b69);
            if (importing) {
                text(g,files.get(n).getFileName().toString(),l+9,top+pitch/2-5,r-l-29,TEXT);
                text(g,">",r-14,top+pitch/2-5,11,CYAN);
            } else {
                var v=history.get(n);
                int half=(r-l)/2;
                text(g,(live?"Сейчас   ":"")+v.name(),l+9,first,r-l-109,live?GREEN:TEXT);
                text(g,v.size(),r-92,first,87,MUTED);
                text(g,stamp(v),l+9,first+12,half-13,MUTED);
                text(g,operation(v),l+half,first+12,half-6,CYAN);
            }
        }
        prev.active=page>0;
        next.active=page<last();
        g.drawCenteredString(font,(page+1)+"/"+(last()+1),l+105,bottom+6,MUTED);
    }

    private void drawReview(GuiGraphics g) {
        int area=r-l;
        text(g,review.source(),l,y+38,area,MUTED);
        text(g,"Контроллер  ·  "+id,l,y+54,area,CYAN);
        for (int i=0;i<2;i++) {
            int top=y+72+i*40;
            var form=i==0?current:review.form();
            card(g,l,top,area,36,i==1,false);
            text(g,i==0?"Сейчас":review.file()!=null?"После импорта":"После отката",l+8,top+6,area-16,i==0?MUTED:GREEN);
            text(g,label(form),l+8,top+20,area-16,TEXT);
        }
        String hint=custom && review.form()==null?"Машины остановятся. Рецепты сохранятся.":
                review.form()==null?"Штатная схема с материалами этого сервера.":
                "Блоки в мире и рецепты останутся на месте.";
        text(g,hint,l,y+157,area,MUTED);
        if (bottom-y>=202 && review.form()!=null) {
            var f=review.form();
            String info=f.id().equals(PaletteCatalog.ZENITH)?"Ось кабины  ·  "+f.liftOrigin().subtract(f.anchor()).toShortString():
                    "Контроллер  ·  "+f.anchor().toShortString()+"      Групп блоков  ·  "+f.blocks().size();
            text(g,info,l,y+171,area,CYAN);
            if (diff!=null && bottom-y>=216)
                text(g,"Добавлено "+diff.added()+"     Убрано "+diff.removed()+"     Заменено "+diff.replaced(),
                        l,y+185,area,TEXT);
        }
    }

    @Override public void render(GuiGraphics g,int mx,int my,float delta) {
        renderBackground(g);
        panel(g,x,y,w,h);
        String title=review==null?getTitle().getString():review.file()!=null?"Импорт JSON":"Версия";
        text(g,title,l,y+13,r-l-(review!=null && review.file()==null?185:89),TEXT);
        g.fill(l,y+30,r,y+31,0xff284463);
        int n=row(mx,my);
        if (review==null) drawRows(g,n); else drawReview(g);
        var status=stale()?"Схемы изменились. Нажми «Назад» для обновления.":message;
        text(g,status,l,bottom-15,r-l,stale()?RED:color);
        super.render(g,mx,my,delta);
        if (my>=bottom-18 && my<bottom && mx>=l && mx<=r)
            g.renderTooltip(font,Component.literal(status),mx,my);
        else if (n>=0 && (w<510 || importing || history.get(n).name().length()>26)) {
            String hint=importing?files.get(n).getFileName().toString():history.get(n).name()+"  ·  "+operation(history.get(n));
            g.renderComponentTooltip(font,List.of(Component.literal(hint),Component.literal("§bЛКМ · проверить схему")),mx,my);
        }
    }
}
