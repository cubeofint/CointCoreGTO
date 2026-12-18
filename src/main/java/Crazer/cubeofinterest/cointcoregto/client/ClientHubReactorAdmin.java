package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorAdminNetwork;
import Crazer.cubeofinterest.cointcoregto.HubResonanceNetwork;
import Crazer.cubeofinterest.cointcoregto.HubReactorGrid;
import Crazer.cubeofinterest.cointcoregto.HubReactorMaterial;
import Crazer.cubeofinterest.cointcoregto.HubReactorPhase;
import Crazer.cubeofinterest.cointcoregto.ProjectParts;
import Crazer.cubeofinterest.cointcoregto.HubReactorWorldNetwork;
import Crazer.cubeofinterest.cointcoregto.HubReactorArchitectNetwork;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

import java.util.ArrayList;
import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.HubReactorAdminNetwork.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorRules.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorWorldNetwork.Action.*;
import static Crazer.cubeofinterest.cointcoregto.client.ClientHubReactor.box;
import static Crazer.cubeofinterest.cointcoregto.client.ClientHubReactorDraft.Row.WEIGHT;
import static Crazer.cubeofinterest.cointcoregto.client.ClientHubReactorDraft.Row.tierLabel;
import static Crazer.cubeofinterest.cointcoregto.client.ClientHubReactorDraft.SETTINGS_PAGE;
import static Crazer.cubeofinterest.cointcoregto.client.ClientHubReactorDraft.section;

/** Keeps unsaved values local, including across resize and validation errors. */
public final class ClientHubReactorAdmin extends Screen {
    // Set only by a full game node. The lightweight hub has no GT registries.
    private static Connection materialServer;
    public static void materialServer(Connection connection) { materialServer=connection; }
    private boolean materialEditor() {
        return materialServer!=null && materialServer==ClientHub.connection() && materialServer.isConnected();
    }
    private static volatile Connection granted;
    public static boolean available() { var c=granted; return c!=null && c.isConnected(); }
    static void reset() { granted=null; }

    public static void receive(Connection connection, Reply data) {
        if (connection!=ClientHub.connection() || !connection.isConnected()) return;
        var mc=Minecraft.getInstance();
        var screen=mc.screen instanceof ClientHubReactorAdmin a ? a : null;
        switch (data.kind()) {
            case DENY -> { reset(); if (screen!=null) mc.setScreen(null); }
            case ALLOW -> granted=connection;
            case OPEN -> {
                ClientHubReactorPreview.clear();
                granted=connection;
                if (screen==null) mc.setScreen(new ClientHubReactorAdmin(data));
                else screen.accept(data);
            }
            case SAVED -> { if (screen!=null) screen.accept(data); }
            case ERROR -> {
                if (screen!=null) {
                    screen.waitUntil=0;
                    screen.site=null;
                    screen.mode=Mode.EDIT;
                    screen.notice=data.error();
                    screen.rebuildWidgets();
                } else if (mc.player!=null) mc.player.displayClientMessage(Component.literal(data.error()),false);
            }
        }
    }

    private static final int TEXT=0xffeef5ff, MUTED=0xff9db2cf, CYAN=0xff61e2ff, GOLD=0xffffbd62,
            GREEN=0xff6be8bb, ERR=0xffff9394, BORDER=0xff294566, LILAC=0xffc7adff;
    private static final int ROWS=6;
    private enum Mode { EDIT, PREVIEW, EXIT, SWITCH, RELOAD, CONTROL, PICK, REMOVE, TIER, SITE }
    private Mode mode=Mode.EDIT;
    private Reply source;
    private ClientHubReactorDraft draft;
    private ClientHubReactorCatalog catalog;
    private ClientHubReactorCatalog.Entry choice;
    private String search="",tag="";
    private List<String> tags=List.of();
    private boolean bag,liquid;
    private int first,editing,resultStart,gx,gy,columns,lines;
    private int phase;
    private List<ClientHubReactorDraft.Row> visibleRows=List.of();
    private Action tagButton;
    private final List<EditBox> fields=new ArrayList<>();
    private int selectedAction;
    private int page, offset, x, y, w, h, start, end, rail, left, top, row, col;
    private long waitUntil;
    private String notice="";
    private Action primary;
    private Site site;


    private ClientHubReactorAdmin(Reply source) {
        super(Component.literal("Настройки проектов"));
        accept(source);
    }

    private void accept(Reply next) {
        if (source==null || source.demo()!=next.demo() || next.kind()!=Kind.SAVED)
            phase=next.rules().phased()?Math.min(next.completed(),HubReactorPhase.ALL.size()-1):0;
        source=next;
        site=null;
        if (page==11 && source.options()==null) page=0;
        draft=new ClientHubReactorDraft(next.rules());
        if (page<SETTINGS_PAGE && page>=draft.lists.size()) page=0;
        first=0;
        mode=Mode.EDIT;
        notice=next.kind()==Kind.SAVED ? "Сохранено  ·  версия "+next.revision() : "";
        waitUntil=0;
        validateDraft();
        if (minecraft!=null) rebuildWidgets();
    }

    private void validateDraft() {
        for (var section:draft.lists) for (var r:section) r.resolve();
        draft.validate();
        if (primary!=null && mode==Mode.EDIT) primary.active=draft.candidate!=null && !draft.changed.isEmpty();
    }

    private boolean phases() { return page==0 && draft.phased; }
    private HubReactorPhase selectedPhase() { return HubReactorPhase.ALL.get(phase); }
    private List<ClientHubReactorDraft.Row> rows() { return visibleRows; }

    private int tierWidth() { return phases() ? Math.max(33,Math.min(45,(end-left)*13/100)) : 0; }
    private int weightWidth() { return Math.max(39,Math.min(55,(end-left)*16/100)); }
    private int materialX(int index) { return end-tierWidth()-weightWidth()-(WEIGHT-index)*col; }

    // Fit long weights and targets in a narrow cell without losing leading digits when focus moves away.
    private final class NumberInput extends EditBox {
        private int tint;
        NumberInput(int x,int y,int width,Component title) {
            super(ClientHubReactorAdmin.this.font,x,y,width,11,title);
        }
        @Override public void setTextColor(int color) {
            super.setTextColor(color);
            tint=color;
        }
        @Override public void renderWidget(GuiGraphics g,int mx,int my,float dt) {
            if (isFocused()) super.renderWidget(g,mx,my,dt);
            else label(g,getValue(),getX(),getY(),getWidth(),tint,false);
        }
    }

    private void buildInputs() {
        boolean pair=page<SETTINGS_PAGE;
        int inputCols=pair?3:draft.settingsColumns;
        start=POWER+(page-SETTINGS_PAGE)*6;
        int n=pair?Math.min(rows().size()-first,5):3;
        row=pair?Math.min(42,(h-126)/5):(h-108)/3;
        col=pair?Math.min(72,(end-left-weightWidth()-tierWidth())*3/10):(end-left-6*(inputCols-1))/inputCols;
        for (int i=0;i<n;i++) {
            int index=first+i;
            var material=pair?rows().get(index):null;
            int mid=top+31+i*row+row/2;
            if (pair) {
                var edit=button(left,mid-row/2,materialX(0)-left-4,row-2,material.name,()->pick(index),4);
                edit.active=!frozen() && !required(material);
                edit.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
                        material.info()+(frozen()?"":required(material)?"\nОбязательная деталь этапа":"\nЗаменить, выбрать тег или удалить"))));
                if (phases()) {
                    var tier=button(end-tierWidth(),mid-row/2,tierWidth(),row-2,material.resonance()?"Хаб":tierLabel(material.minTier),()->{
                        editing=index;
                        show(Mode.TIER);
                    },6);
                    tier.active=!frozen() && !material.resonance();
                    if (material.resonance()) tier.setTooltip(Tooltip.create(Component.literal(
                            "Кристаллы поступают через общие врата в хабе.\nЦель одна на оба сервера.")));
                    else tier.setTooltip(Tooltip.create(Component.literal(material.name+"\n"+(material.minTier<0?
                            "Прежние условия поставки":"«Зенит» от "+tierLabel(material.minTier))+
                            (frozen()?"":"\nНажмите для выбора минимального яруса"))));
                }
            }
            for (int side=0;side<inputCols;side++) {
                int key=pair?side:start+side*3+i;
                boolean weight=pair && side==WEIGHT;
                int l=pair?materialX(side):left+side*(col+6);
                var input=new NumberInput(l+5,mid+(pair?-4:3),(weight?weightWidth():col)-10,
                        Component.literal(weight?material.name+" · Вес "+material.weightUnit():pair?material.name:FIELDS.get(key).label()));
                input.setBordered(false);
                if (weight) {
                    input.setFilter(v->v.matches("[0-9]*"));
                    input.setTooltip(Tooltip.create(Component.literal(material.name+" · Вес "+material.weightUnit()
                            +"\nЦелое число от 1 до "+material.maxWeight()+" для обоих серверов."
                            +"\nОграничивает один рейс «Зенита».\nСуточная квота сохраняется.")));
                } else {
                    input.setMaxLength(pair?16:7);
                    input.setFilter(v->pair?v.matches("[0-9]*([.,][0-9]*)?[kKкКmMмМ]?"):v.matches("[0-9]{0,7}"));
                }
                String[] values=pair?material.inputs:draft.draft;
                input.setValue(values[key]);
                boolean shared=pair && material.resonance();
                input.setResponder(value->{
                    values[key]=value;
                    if (shared && key==0) values[1]=value;
                    notice="";validateDraft();
                });
                if (shared && side>0) input.visible=false;
                input.setEditable(!frozen() && input.visible);
                input.active=!frozen() && input.visible;
                fields.add(addRenderableWidget(input));
            }
        }
        if (pair) {
            int base=y+h-57;
            int space=end-left-82;
            int add=Math.min(122,(space-4)*55/100);
            button(left,base,add,19,add<94?"+ Ресурс":"+ Добавить ресурс",()->pick(-1),0)
                    .active=!frozen() && rows().size()<HubReactorMaterial.LIMIT;
            if (phases()) {
                var preset=button(left+add+4,base,Math.min(116,space-add-4),19,space<157?"Сброс":"Сброс этапа",()->{
                    draft.resetPhase(phase,source.demo());
                    first=0;
                    validateDraft();
                    show(Mode.EDIT);
                },0);
                preset.active=!frozen();
                preset.setTooltip(Tooltip.create(Component.literal("Загрузить стандартную смету только для "+selectedPhase().label()
                        +"\nИзменится черновик. Взносы игроков сохранятся.")));
            } else if (!ClientHub.onLobby()) {
                var additions=ProjectParts.missing(page,source.demo(),rows().stream().map(r->r.id).toList());
                boolean fits=rows().size()+additions.size()<=HubReactorMaterial.LIMIT;
                var preset=button(left+add+4,base,Math.min(116,space-add-4),19,space<157?"+ COINT":"+ Комплект COINT",()->{
                    if (frozen() || !fits || additions.isEmpty()) return;
                    first=rows().size()/5*5;
                    for (var part:additions) rows().add(new ClientHubReactorDraft.Row(part));
                    validateDraft();
                    show(Mode.EDIT);
                },2);
                preset.active=!frozen() && fits && !additions.isEmpty();
                String tip=frozen()?"Этап завершён":additions.isEmpty()?"Комплект уже добавлен":
                        !fits?"Освободите строк для комплекта · "+additions.size():
                        "Добавить в черновик · "+section(page)+"\n"+String.join("\n",additions.stream()
                                .map(m->ClientHubReactorCatalog.entry(m.id()).name()+" × "+m.normal()).toList())
                                +"\nСуществующие квоты сохранятся";
                preset.setTooltip(Tooltip.create(Component.literal(tip)));
            }
            if (rows().size()>5) {
                button(end-77,base,20,19,"‹",()->turn(-1),0).active=first>0;
                button(end-20,base,20,19,"›",()->turn(1),0).active=first+5<rows().size();
            }
        }
    }

    private void turn(int by) {
        if (first+by*5>=0 && first+by*5<rows().size()) { first+=by*5; rebuildWidgets(); }
    }

    private void renderInputs(GuiGraphics g,int mx,int my,boolean pair) {
        String help=frozen()?"Этап завершён. Цели зафиксированы.":
                page==9?"Проценты. Ноль отключает вариант со следующего цикла.":
                page==10?"Секунды. Действуют со следующего голосования.":
                (end-left<255?"Вес за 1 шт. или 1 000 мБ":"Вес за 1 шт. или 1 000 мБ   ·   Цели  1K = 1 000    1M = 1 000 000");
        int inputCols=pair?3:draft.settingsColumns;
        for (int j=0;j<fields.size();j++) {
            var field=fields.get(j);
            int i=j/inputCols,side=j%inputCols,l=field.getX()-5;
            boolean weight=pair && side==WEIGHT;
            int base=top+31+i*row,mid=base+row/2;
            int value,before,min=1,max=CAP;
            if (pair) {
                var r=rows().get(first+i);
                if (r.resonance() && side>0) {
                    if (side==1) label(g,"Общая цель",l+2,mid-4,end-tierWidth()-l-2,0xffdfbaff,false);
                    continue;
                }
                var old=draft.original(page,r);
                before=old==null?0:weight?old.weight():old.goal(side);
                if (weight) max=r.maxWeight();
                value=r.amount(side);
            } else {
                int k=start+side*3+i;
                var f=FIELDS.get(k);
                before=source.rules().values().get(k);
                value=draft.draft[k].isEmpty()?-1:Integer.parseInt(draft.draft[k]);
                min=f.min();
                max=f.max();
                box(g,l,base,col,row-2,0xff102039);
                label(g,f.label()+(page==9?"  %":""),l+5,mid-11,col-9,TEXT,false);
            }
            int tint=value<min || value>max?ERR:value!=before?GREEN:weight?LILAC:side==0?CYAN:GOLD;
            field.setTextColor(tint);
            int yy=field.getY()-3,span=field.getWidth()+10;
            box(g,l,yy,span-2,14,field.isFocused()?tint:BORDER);
            box(g,l+1,yy+1,span-4,12,0xff081628);
            if (field.isMouseOver(mx,my) || field.isFocused()) {
                if (weight) help="Вес "+rows().get(first+i).weightUnit()+"  ·  "+field.getValue()+" / "+max+(before==0?"":"  ·  Было "+before);
                else help=pair?(rows().get(first+i).resonance()?"Хаб":side==0?"Normal":"Expert")+"   ·   "+(value<1?"Введите от 1 до 50M":"Итого  "+value)
                        +(before==0?"":"    ·    Было  "+before):"От "+min+" до "+max+"   ·   Было "+before;
                if (page==10 && value>=min && value<=max) help+="   ·   "+HubReactorGrid.timer(value*1000);
            }
        }
        if (pair) {
            String count=rows().size()>5?(first/5+1)+" / "+((rows().size()+4)/5):rows().size()+" / "+HubReactorMaterial.LIMIT;
            label(g,count,end-50,y+h-52,28,MUTED,false);
        }
        label(g,help,left+3,top+19,end-left-3,frozen()?GREEN:MUTED,false);
        String status=!notice.isEmpty()?notice:!draft.invalid.isEmpty()?draft.invalid:draft.changed.isEmpty()?"Версия "+source.revision():
                "Изменений  "+draft.changed.size();
        if (w>=430 && notice.isEmpty() && draft.invalid.isEmpty()) status+="   ·   "+(source.demo()?"Демо":"Сезон");
        label(g,status,left,y+h-24,end-left-104,!draft.invalid.isEmpty() || !notice.isEmpty() && !notice.startsWith("Сохранено")
                ?ERR:!draft.changed.isEmpty()||!notice.isEmpty()?GREEN:MUTED,false);
    }

    private boolean required(ClientHubReactorDraft.Row row) {
        return phases() && (row.resonance() || row.id.equals(selectedPhase().component));
    }

    private void initTier() {
        var row=rows().get(editing);
        int stride=(h-119)/3;
        int width=(w-16)/3;
        for (var level:HubReactorPhase.ALL) {
            int tier=level.ordinal();
            int max=HubReactorMaterial.maxWeight(tier);
            int l=x+10+tier%3*width, base=top+35+tier/3*stride;
            var button=button(l,base,width-4,stride-4,level.tier+"  ·  "+max,()->setTier(tier),tier==row.minTier?2:0);
            button.setTooltip(Tooltip.create(Component.literal("Минимальный «Зенит» "+level.tier+
                    "\nГрузоподъёмность  "+max+(row.amount(WEIGHT)>max?"\nДля этого яруса уменьшите вес груза":""))));
        }
        button(x+10,y+h-30,77,21,"Назад",()->show(Mode.EDIT),0);
        if (row.legacy) button(end-143,y+h-30,143,21,"Прежние условия",()->setTier(-1),0);
    }
    private void setTier(int tier) {
        if (frozen()) return;
        var row=rows().get(editing);
        row.minTier=tier;
        show(Mode.EDIT);
    }
    private void renderTier(GuiGraphics g) {
        var row=rows().get(editing);
        ClientHubReactorCatalog.draw(g,row.id,row.icon,x+12,top);
        label(g,selectedPhase().label()+"  /  "+row.name,x+36,top+4,w-52,TEXT,true);
        label(g,"Ярус и грузоподъёмность за рейс  ·  Вес "+row.weightUnit()+"  "+row.inputs[WEIGHT],x+12,top+20,w-24,MUTED,false);
        label(g,"Выбранный ярус и все более высокие принимают этот груз через МЭ.",x+12,y+h-46,w-24,CYAN,false);
    }

    private void pick(int index) {
        if (frozen() || index>=0 && required(rows().get(index))) return;
        editing=index;
        if (catalog==null) catalog=new ClientHubReactorCatalog();
        search="";
        bag=false;
        resultStart=0;
        liquid=index>=0 && HubReactorMaterial.liquid(rows().get(index).id);
        catalog.filter(search,false,liquid);
        choose(index<0?null:ClientHubReactorCatalog.entry(rows().get(index).id));
        if (index>=0) tag=rows().get(index).tag;
        show(Mode.PICK);
    }
    private void choose(ClientHubReactorCatalog.Entry value) {
        choice=value;
        tags=value==null?List.of():value.tags();
        tag="";
        notice="";
    }
    private void applyItem() {
        if (choice==null || frozen()) return;
        for (int i=0;i<rows().size();i++) if (i!=editing) {
            var other=rows().get(i);
            if (other.id.equals(choice.id()) || !tag.isEmpty() && tag.equals(other.tag)) {
                notice="Предмет или тег уже есть в этом списке";
                return;
            }
        }
        var original=editing<0?null:rows().get(editing);
        var entry=ClientHubReactorDraft.Row.select(choice.id(),tag,original,phases()?phase:-1);
        if (editing<0) first=rows().size()/5*5;
        draft.put(page,original,entry);
        show(Mode.EDIT);
    }
    private void removeItem() {
        if (rows().size()>1 && !frozen() && !required(rows().get(editing))) {
            first=Math.min(first,(rows().size()-2)/5*5);
            draft.lists.get(page).remove(rows().get(editing));
        }
        show(Mode.EDIT);
    }

    private int capacity() { return columns*lines; }
    private void more(int by) {
        int next=resultStart+capacity()*by;
        if (next>=0 && next<catalog.results().size()) resultStart=next;
    }
    private void initPicker() {
        columns=(w-20)/24;
        lines=Math.max(1,(h-148)/24);
        resultStart=resultStart/capacity()*capacity();
        gx=x+(w-columns*24)/2;
        gy=top+31;
        button(x+10,top+2,54,20,"Сборка",()->filter(false,false),bag||liquid?0:2);
        button(x+67,top+2,64,20,"Инвентарь",()->filter(true,false),bag?2:0);
        button(x+134,top+2,65,20,"Жидкости",()->filter(false,true),liquid?2:0);
        var input=new EditBox(font,x+204,top+3,w-215,18,Component.literal("Поиск по названию или ID"));
        input.setMaxLength(128);
        input.setHint(Component.literal("Название или ID"));
        input.setValue(search);
        input.setResponder(s->{search=s;resultStart=0;catalog.filter(s,bag,liquid);});
        fields.add(addRenderableWidget(input));
        setInitialFocus(input);
        int base=y+h-31;
        button(x+10,base,55,21,"Назад",()->show(Mode.EDIT),0);
        if (editing>=0) button(x+69,base,62,21,"Удалить",()->show(Mode.REMOVE),5).active=rows().size()>1;
        button(end-112,base-47,22,18,"‹",()->more(-1),0);
        button(end-22,base-47,22,18,"›",()->more(1),0);
        tagButton=button(x+10,base-23,w-20,18,"",()->{
            int i=tags.indexOf(tag)+1;
            tag=i==tags.size()?"":tags.get(i);
            notice="";
        },0);
        primary=button(end-96,base,96,21,editing<0?"Добавить":"Применить",this::applyItem,1);
        primary.active=choice!=null;
    }
    private void filter(boolean inventory,boolean liquid) {
        bag=inventory;
        this.liquid=liquid;
        choose(null);
        resultStart=0;
        search="";
        catalog.filter(search,bag,liquid);
        rebuildWidgets();
    }
    private int hoveredItem(double mx,double my) {
        if (mx<gx || my<gy || mx>=gx+columns*24 || my>=gy+lines*24) return -1;
        int i=resultStart+((int)my-gy)/24*columns+((int)mx-gx)/24;
        return i<catalog.results().size()?i:-1;
    }
    @Override public boolean mouseClicked(double mx,double my,int key) {
        if (mode==Mode.PICK && key==0) {
            int i=hoveredItem(mx,my);
            if (i>=0) {
                var old=editing<0?null:rows().get(editing);
                choose(catalog.results().get(i));
                if (old!=null && old.id.equals(choice.id())) tag=old.tag;
                primary.active=true;
                return true;
            }
        }
        return super.mouseClicked(mx,my,key);
    }
    @Override public boolean mouseScrolled(double mx,double my,double delta) {
        if (delta!=0 && waitUntil==0) {
            if (mode==Mode.PICK) { more(delta>0?-1:1); return true; }
            if (mode==Mode.EDIT && page<SETTINGS_PAGE && mx>=left && mx<=end && rows().size()>5) {
                turn(delta>0?-1:1);
                return true;
            }
        }
        return super.mouseScrolled(mx,my,delta);
    }
    private void renderPicker(GuiGraphics g,int mx,int my) {
        var entries=catalog.results();
        int hover=hoveredItem(mx,my);
        for (int i=0;i<capacity() && resultStart+i<entries.size();i++) {
            var e=entries.get(resultStart+i);
            int l=gx+i%columns*24,base=gy+i/columns*24;
            boolean selected=choice!=null && choice.id().equals(e.id());
            box(g,l,base,23,23,selected?CYAN:hover==resultStart+i?0xff6090ba:0xff162b45);
            box(g,l+1,base+1,21,21,selected?0xff254687:0xff102039);
            ClientHubReactorCatalog.draw(g,e.id(),e.stack(),l+3,base+3);
        }
        if (entries.isEmpty()) label(g,catalog.scanning()?"Идёт поиск…":"Ресурсов не найдено",gx+3,gy+9,w-32,MUTED,false);
        int base=y+h-78;
        if (choice!=null) {
            ClientHubReactorCatalog.draw(g,choice.id(),choice.stack(),x+11,base+1);
            label(g,choice.name(),x+33,base,end-x-150,TEXT,true);
            label(g,HubReactorMaterial.registryId(choice.id()),x+33,base+10,end-x-150,MUTED,false);
        } else label(g,"Выберите ресурс",x+12,base+5,end-x-130,MUTED,false);
        int total=Math.max(1,(entries.size()+capacity()-1)/capacity());
        label(g,(resultStart/capacity()+1)+" / "+total+(catalog.scanning()?" …":""),end-82,base+5,57,TEXT,false);
        tagButton.active=choice!=null && (!tags.isEmpty() || !tag.isEmpty());
        String hint=choice==null?"Будут приниматься обычные предметы без NBT":tag.isEmpty()?
                (choice.id().equals(HubReactorMaterial.STEEL)?"Пластины GT и Ad Astra":"Только этот предмет")+
                (tags.isEmpty()?"   ·   нет тегов":"    /    Выбрать тег аналогов  ›"):"Аналоги по тегу   #"+tag+"    ›";
        tagButton.setMessage(Component.literal(liquid?"МЭ-приёмник  ·  1K мБ = 1 ведро  ·  1M мБ = 1 000 вёдер":hint));
        if (!notice.isEmpty()) label(g,notice,x+(editing>=0?136:69),y+h-24,w-(editing>=0?247:185),ERR,false);
        if (hover>=0) {
            var e=entries.get(hover);
            g.renderTooltip(font,List.of(Component.literal(e.name()).getVisualOrderText(),
                    Component.literal(HubReactorMaterial.registryId(e.id())).withStyle(net.minecraft.ChatFormatting.GRAY).getVisualOrderText()),mx,my);
        }
    }

    // The hub sends management options only to OP 3 in its overworld. The
    // project editor permission alone is not enough to change world blocks.
    private boolean canManageSite() {
        var connection=ClientHub.connection();
        return source.options()!=null && connection!=null && connection==granted && connection.isConnected()
                && HubReactorWorldNetwork.supported(connection);
    }

    public static void siteReply(Connection connection,HubReactorWorldNetwork.Reply data) {
        if (connection==granted && Minecraft.getInstance().screen instanceof ClientHubReactorAdmin screen
                && screen.mode==Mode.SITE && screen.waitUntil!=0 && screen.canManageSite())
            screen.site.accept(data);
    }

    /** Independent of the unsaved rules draft and of the collection pause. */
    private final class Site {
        private final String[] coords={"","",""};
        private int radius=Crazer.cubeofinterest.cointcoregto.HubReactorAurora.RADIUS;
        private int height=Crazer.cubeofinterest.cointcoregto.HubReactorAurora.HEIGHT;
        private int turns;
        private Action preview;
        private HubReactorWorldNetwork.Request pending;
        private HubReactorWorldNetwork.Reply state;
        private boolean checked,removing;
        private String message="";

        Site() {
            if (minecraft.player!=null) setCenter(minecraft.player.blockPosition());
        }

        private void setCenter(BlockPos p) {
            coords[0]=Integer.toString(p.getX());
            coords[1]=Integer.toString(p.getY());
            coords[2]=Integer.toString(p.getZ());
        }

        private BlockPos center() {
            try {
                return new BlockPos(Integer.parseInt(coords[0]),Integer.parseInt(coords[1]),Integer.parseInt(coords[2]));
            } catch (NumberFormatException incomplete) { return null; }
        }

        private boolean bound() { return state!=null && state.bound(); }

        private void request(HubReactorWorldNetwork.Action action) {
            if (site!=this || mode!=Mode.SITE || waitUntil!=0 || !canManageSite()) return;
            if (action==STATUS) {
                if (checked || removing) return;
                pending=new HubReactorWorldNetwork.Request(STATUS,BlockPos.ZERO,0,null);
            } else if (action==CHECK) {
                var p=center();
                if (bound() || checked || p==null) return;
                pending=new HubReactorWorldNetwork.Request(CHECK,p,turns,null);
            } else {
                if (state==null || state.token()==null) return;
                var expected=checked?BIND:removing?REMOVE:state.paused()?RESUME:PAUSE;
                if (action!=expected || !checked && !bound()) return;
                pending=new HubReactorWorldNetwork.Request(action,state.center(),state.turns(),state.token());
            }
            waitUntil=Util.getMillis()+12000;
            HubReactorWorldNetwork.request(pending);
            rebuildWidgets();
        }

        private void accept(HubReactorWorldNetwork.Reply data) {
            if (pending==null) return;
            checked=pending.action()==CHECK && !data.bound() && data.token()!=null
                    && data.center().equals(pending.center()) && data.turns()==pending.turns();
            removing=false;
            state=data;
            radius=data.radius();
            height=data.height();
            message=data.message();
            pending=null;
            waitUntil=0;
            rebuildWidgets();
        }

        private void back() {
            if (checked || removing) {
                if (checked) message="";
                checked=removing=false;
                rebuildWidgets();
            } else show(Mode.EDIT);
        }

        private void preview() {
            BlockPos p=center();
            if (state==null || bound() || p==null || !canManageSite() || waitUntil!=0) return;
            // Return to the same draft. A preview never authorizes or confirms a placement.
            ClientHubReactorPreview.start(state,p,turns,(position,rotation)->{
                if (mode!=Mode.SITE || site!=this || !canManageSite()) return;
                checked=false;
                if (position!=null) {
                    setCenter(position);
                    turns=rotation;
                    message="Выбрано в мире. Для монтажа проверьте место ещё раз.";
                }
                minecraft.setScreen(ClientHubReactorAdmin.this);
            });
        }

        private void previewButton(int l,int t,int width) {
            preview=button(l,t,width,21,"Примерить в мире",this::preview,0);
            preview.active=state!=null && center()!=null;
            preview.setTooltip(Tooltip.create(Component.literal(
                    "Посмотреть готовый реактор в натуральную величину, сдвинуть или повернуть.\nВидно только вам. Блоки в хабе останутся на месте.")));
        }
        private int line(int i) { return top+4+i*(26+Math.max(0,(h-232)/6)); }
        private int column(int i) { return x+10+i*(w-16)/3; }
        private void fill(BlockPos p) {
            setCenter(p);
            message="";
            rebuildWidgets();
        }

        private void init() {
            button(x+10,y+h-30,77,21,"Назад",this::back,0);
            if (checked || removing) {
                if (checked) previewButton(x+10,line(3),Math.min(140,w/2-14));
                // Keep confirmation away from the original button, even on a double click.
                var confirm=removing?REMOVE:BIND;
                button(end-154,y+h-30,154,21,removing?"Подтвердить разборку":"Подтвердить монтаж",
                        ()->request(confirm),removing?5:1);
                return;
            }
            button(end-85,y+h-30,85,21,"Обновить",()->request(STATUS),0);
            if (bound()) {
                if (state.token()==null) return;
                boolean paused=state.paused();
                button(x+10,line(3),(w-24)/2,21,paused?"Продолжить монтаж":"Пауза монтажа",
                        ()->request(paused?RESUME:PAUSE),paused?1:0);
                button(x+w/2+2,line(3),(w-24)/2,21,"Разобрать",()->{
                    removing=true;
                    rebuildWidgets();
                },5);
                return;
            }
            for (int i=0;i<3;i++) {
                int axis=i,l=column(i);
                var field=new EditBox(font,l+18,line(1)+6,column(i+1)-l-27,11,Component.literal("XYZ".substring(i,i+1)));
                field.setBordered(false);
                field.setMaxLength(9);
                field.setFilter(v->v.matches("-?[0-9]{0,8}"));
                field.setValue(coords[i]);
                field.setResponder(v->{
                    coords[axis]=v;
                    message="";
                    primary.active=center()!=null;
                    preview.active=state!=null && primary.active;
                });
                fields.add(addRenderableWidget(field));
            }
            button(column(0),line(2),column(1)-column(0)-4,21,"Мои координаты",()->{
                if (minecraft.player!=null) fill(minecraft.player.blockPosition());
            },0);
            BlockPos hit=minecraft.hitResult instanceof BlockHitResult result && result.getType()==HitResult.Type.BLOCK
                    ?result.getBlockPos().above():null;
            var aim=button(column(1),line(2),column(2)-column(1)-4,21,"По прицелу",()->fill(hit),0);
            aim.active=hit!=null;
            aim.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.literal(
                    hit==null?"Перед открытием меню наведите прицел на блок":"Центр над блоком прицела")));
            button(column(2),line(2),end-column(2),21,"Фасад · "+ClientHubReactorPreview.facing(turns)+" ›",()->{
                turns=(turns+1)%4;
                message="";
                rebuildWidgets();
            },0);
            previewButton(x+10,line(3),Math.min(140,w/2-14));
            primary=button(end-120,line(3),120,21,"Проверить место",()->request(CHECK),1);
            primary.active=center()!=null;
        }

        private void render(GuiGraphics g) {
            int l=x+10,span=end-l;
            int width=2*radius+1;
            String dimensions=width+" × "+height+" × "+width;
            if (!bound() && !checked) {
                label(g,"Центр нижнего слоя   ·   Объём "+dimensions,l,line(0)+5,span,CYAN,true);
                for (int i=0;i<3;i++) {
                    var field=fields.get(i);
                    int xx=column(i),size=column(i+1)-xx-4;
                    box(g,xx,line(1),size,21,field.isFocused()?CYAN:BORDER);
                    box(g,xx+1,line(1)+1,size-2,19,0xff081628);
                    label(g,"XYZ".substring(i,i+1),xx+5,line(1)+6,10,CYAN,true);
                }
                if (span>390) label(g,"X и Z ±"+radius+"   ·   Y … Y+"+(height-1),l+150,line(3)+6,span-276,MUTED,false);
            } else {
                var p=state.center();
                String title=checked?"Начать монтаж реактора?":removing?"Разобрать реактор?":
                        state.paused()?"Монтаж приостановлен":"Площадка привязана";
                label(g,title+"   ·   "+dimensions,l,line(0)+5,span,removing?ERR:state.paused()?GOLD:CYAN,true);
                box(g,l,line(1),span,21,0xff102039);
                label(g,"Центр   "+p.getX()+"   "+p.getY()+"   "+p.getZ()+"      /      Фасад · "+ClientHubReactorPreview.facing(state.turns()),
                        l+6,line(1)+6,span-12,TEXT,true);
                if (checked || removing) {
                    label(g,"X  "+(p.getX()-radius)+" … "+(p.getX()+radius)+"     Y  "+p.getY()+" … "+(p.getY()+height-1)
                            +"     Z  "+(p.getZ()-radius)+" … "+(p.getZ()+radius),l,line(2)+6,span,MUTED,false);
                    int inset=checked?preview.getWidth()+6:0;
                    label(g,removing?"Будут сняты только блоки проекта. Вклады сохранятся.":
                            "В хабе появятся блоки по прогрессу текущего проекта.",l+inset,line(3)+6,span-inset,GOLD,false);
                } else if (state.token()==null) {
                    label(g,"Управление временно недоступно.",l,line(2)+6,span,GOLD,false);
                    label(g,"Нажмите «Обновить», чтобы проверить состояние.",l,line(3)+6,span,MUTED,false);
                } else label(g,"Пауза монтажа не останавливает сбор ресурсов.",l,line(2)+6,span,MUTED,false);
            }
            int base=line(4),room=y+h-37-base;
            String text=message.isBlank()?source.options().status():message;
            var lines=font.split(Component.literal(text).withStyle(ClientHubTabFonts.body()),span-12);
            float scale=Math.min(1f,(float)(room-8)/Math.max(1,lines.size()*11));
            box(g,l,base,span,room,0xff102039);
            g.pose().pushPose();
            g.pose().translate(l+6,base+5,0);
            g.pose().scale(scale,scale,1);
            for (int i=0;i<lines.size();i++) g.drawString(font,lines.get(i),0,11*i,checked?GREEN:TEXT,false);
            g.pose().popPose();
        }
    }

    private void show(Mode next) {
        if (next!=Mode.SITE) site=null;
        mode=next;
        offset=0;
        notice="";
        rebuildWidgets();
    }
    private void confirm(Mode action) {
        if (waitUntil!=0) return;
        if (draft.changed.isEmpty()) execute(action);
        else show(action);
    }
    private void execute(Mode action) {
        if (waitUntil!=0) return;
        if (action==Mode.EXIT) { super.onClose(); return; }
        if (!available() || granted!=ClientHub.connection()) { super.onClose(); return; }
        waitUntil=Util.getMillis()+12000;
        if (action==Mode.CONTROL) {
            HubReactorAdminNetwork.request(new Control(source.options().token(),selectedAction));
            rebuildWidgets();
            return;
        }
        boolean save=action==Mode.PREVIEW;
        HubReactorAdminNetwork.request(new Request(action==Mode.SWITCH?!source.demo():source.demo(),
                source.revision(),save?draft.candidate:null));
        rebuildWidgets();
    }

    @Override public void tick() {
        if (granted==null || granted!=ClientHub.connection()) { super.onClose(); return; }
        if (waitUntil!=0 && Util.getMillis()>waitUntil) {
            waitUntil=0;
            show(Mode.EDIT);
            notice="Нет ответа. Обновите данные.";
        }
        fields.forEach(EditBox::tick);
        if (mode==Mode.PICK) catalog.tick();
    }

    @Override public void onClose() {
        if (waitUntil!=0) return;
        if (mode==Mode.EDIT) confirm(Mode.EXIT);
        else if (mode==Mode.SITE) site.back();
        else show(Mode.EDIT);
    }
    @Override public boolean isPauseScreen() { return false; }
    private boolean frozen() {
        return source.rules().phased() ? phases() && phase<source.completed() : page<source.completed();
    }

    @Override protected void init() {
        fields.clear();
        primary=null;
        w=Math.min(546,width-10);
        h=Math.min(320,height-8);
        x=(width-w)/2;
        y=(height-h)/2;
        end=x+w-10;
        rail=Math.min(148,w/3);
        if (phases()) rail=Math.min(139,w*26/100);
        left=x+rail+13;
        top=y+33;
        visibleRows=page<SETTINGS_PAGE?draft.rows(page,phases()?phase:-1):List.of();
        if (waitUntil!=0) return;
        if (mode==Mode.PICK) { initPicker(); return; }
        if (mode==Mode.TIER) { initTier(); return; }
        if (mode==Mode.SITE) { site.init(); return; }
        if (mode!=Mode.EDIT) {
            button(x+10,y+h-30,77,21,"Назад",()->show(Mode.EDIT),0);
            if (mode==Mode.PREVIEW && draft.changed.size()>ROWS) {
                button(x+w/2-48,y+h-30,23,21,"‹",()->{offset-=ROWS;rebuildWidgets();},0).active=offset>0;
                button(x+w/2+25,y+h-30,23,21,"›",()->{offset+=ROWS;rebuildWidgets();},0).active=offset+ROWS<draft.changed.size();
            }
            button(end-99,y+h-30,99,21,mode==Mode.REMOVE?"Удалить":mode==Mode.PREVIEW?"Сохранить":"Продолжить",()->{if (mode==Mode.REMOVE) removeItem(); else execute(mode);},mode==Mode.REMOVE?5:1);
            return;
        }
        if (materialEditor()) {
            button(end-244,y+6,81,20,"Мультиблоки",()->{
                if (materialEditor() && draft.changed.isEmpty() && minecraft.getConnection()!=null)
                    minecraft.getConnection().sendCommand("projectmaterials");
            },2).active=draft.changed.isEmpty();
        }
        button(end-159,y+6,63,20,source.demo()?"Демо ⇄":"Сезон ⇄",()->confirm(Mode.SWITCH),0);
        button(end-92,y+6,66,20,"Обновить",()->confirm(Mode.RELOAD),0);
        button(end-22,y+6,22,20,"×",this::onClose,0);
        int hidden=SETTINGS_PAGE-draft.lists.size();
        int extra=draft.phased?HubReactorPhase.ALL.size()-1:0;
        int pages=(source.options()==null?11:12)-hidden+extra;
        for (int i=0;i<pages;i++) {
            int base=top+i*(h-75)/pages, next=top+(i+1)*(h-75)/pages;
            if (draft.phased && i<=extra) {
                var which=HubReactorPhase.ALL.get(i);
                boolean done=source.rules().phased() && i<source.completed();
                var tab=button(x+8,base,rail-5,next-base-1,(done?"✓ ":"")+which.label(),()->{
                    first=0;page=0;phase=which.ordinal();
                    show(Mode.EDIT);
                },phases() && phase==i?2:3);
                tab.setTooltip(Tooltip.create(Component.literal(which.label()+(done?"  ·  Завершён":""))));
                continue;
            }
            int index=i-extra<draft.lists.size()?i-extra:i-extra+hidden;
            button(x+8,base,rail-5,next-base-1,section(index),()->{first=0;page=index;show(Mode.EDIT);},index==page?2:3);
        }
        if (page==11) {
            var labels=source.options().labels();
            for (int i=0;i<labels.size();i++) {
                int index=i;
                button(left,top+62+32*i,end-left,24,labels.get(i),()->{
                    selectedAction=index;
                    show(Mode.CONTROL);
                },i+1==labels.size()?1:0).active=draft.changed.isEmpty();
            }
            if (canManageSite()) button(x+8,y+h-30,rail-5,21,"Площадка реактора",()->{
                if (!canManageSite() || mode!=Mode.EDIT || waitUntil!=0) return;
                site=new Site();
                mode=Mode.SITE;
                site.request(STATUS);
            },0);
            if (canManageSite() && HubReactorArchitectNetwork.supported(ClientHub.connection()))
                button(left,y+h-30,Math.min(134,end-left-104),21,"Чертежи",()->
                    HubReactorArchitectNetwork.request(HubReactorArchitectNetwork.Request.simple(
                            HubReactorArchitectNetwork.Action.OPEN,BlockPos.ZERO)),2).active=draft.changed.isEmpty();
            if (HubResonanceNetwork.supported(ClientHub.connection()))
                button(end-100,y+h-30,100,21,"Резонанс",HubResonanceNetwork::request,2).active=draft.changed.isEmpty();
            else button(end-100,y+h-30,100,21,"К настройкам",()->{page=0;show(Mode.EDIT);},0);
            return;
        }
        for (var r:visibleRows) r.resolve();
        buildInputs();
        var reset=button(x+8,y+h-30,rail-5,21,phases()?"Сброс 9 этапов":page==0?"Аврора · 9 этапов":"По умолчанию",()->{
            draft.reset(page,source.demo());
            first=0;
            validateDraft();
            show(Mode.EDIT);
        },0);
        reset.active=!frozen() && (!phases() || source.completed()==0);
        if (phases()) reset.setTooltip(Tooltip.create(Component.literal("Загрузить стандартные сметы всех девяти этапов в черновик."
                +"\nПосле завершения первого этапа доступен сброс только открытых смет.")));
        primary=button(end-100,y+h-30,100,21,"Проверить",()->show(Mode.PREVIEW),1);
        validateDraft();
    }

    private Action button(int x,int y,int w,int h,String text,Runnable run,int kind) {
        return addRenderableWidget(new Action(x,y,w,h,text,run,kind));
    }

    private void label(GuiGraphics g,String value,int x,int y,int max,int tint,boolean bold) {
        var c=Component.literal(value).withStyle(bold ? ClientHubTabFonts.heading() : ClientHubTabFonts.body());
        float scale=Math.min(1f,(float)max/Math.max(1,font.width(c)));
        g.pose().pushPose();
        g.pose().translate(x,y+4-4*scale,0);
        g.pose().scale(scale,scale,1);
        g.drawString(font,c,0,0,tint,false);
        g.pose().popPose();
    }

    @Override public void render(GuiGraphics g,int mx,int my,float dt) {
        renderBackground(g);
        box(g,x,y,w,h,BORDER);
        box(g,x+1,y+1,w-2,h-2,0xff081323);
        g.fill(x+8,y+30,end,y+31,BORDER);
        String profile=source.demo()?"Демо":"Сезон";
        String header=switch (mode) {
            case SITE -> "Управление   /   Площадка реактора";
            case PICK -> (phases()?selectedPhase().label():section(page))+"   /   "+(editing<0?"Добавить ресурс":"Изменить ресурс");
            case TIER -> "Минимальный ярус «Зенита»";
            case EDIT -> phases()?"Смета  /  "+selectedPhase().label():"Настройки проектов";
            default -> "Настройки проектов   /   "+profile;
        };
        label(g,header,x+11,y+12,mode==Mode.EDIT?w-(materialEditor()?269:184):w-24,TEXT,true);
        if (waitUntil!=0) {
            label(g,"Ждём ответ сервера…",x+w/2-60,y+h/2-4,120,CYAN,false);
            return;
        }
        if (mode==Mode.EDIT) renderFields(g,mx,my);
        else if (mode==Mode.PICK) renderPicker(g,mx,my);
        else if (mode==Mode.TIER) renderTier(g);
        else if (mode==Mode.SITE) site.render(g);
        else renderReview(g);
        super.render(g,mx,my,dt);
    }

    private void renderFields(GuiGraphics g,int mx,int my) {
        if (page==11) {
            var opts=source.options();
            label(g,"Управление сбором   /   "+(source.demo()?"Демо":"Сезон"),left+4,top+7,end-left-8,CYAN,true);
            label(g,opts.status(),left+4,top+26,end-left-8,TEXT,true);
            String help=opts.labels().isEmpty()?"Для этого режима сейчас нет доступных действий.":
                    !draft.changed.isEmpty()?"Сначала сохраните или отмените правки.":"Действие затронет оба сервера.";
            label(g,help,left+4,top+42,end-left-8,MUTED,false);
            if (!notice.isEmpty()) label(g,notice,left,top+127,end-left,ERR,false);
            return;
        }
        boolean pair=page<SETTINGS_PAGE;
        if (pair) {
            label(g,page<6?"Материал":"Груз",left+3,top+6,materialX(0)-left-7,MUTED,false);
            label(g,"Normal",materialX(0)+5,top+6,col-6,CYAN,true);
            label(g,"Expert",materialX(1)+5,top+6,col-6,GOLD,true);
            label(g,"Вес",materialX(WEIGHT)+5,top+6,weightWidth()-6,LILAC,true);
            if (phases()) label(g,"Зенит",end-tierWidth()+2,top+6,tierWidth()-4,GREEN,true);
        } else {
            label(g,"Реактор",left+5,top+6,col-7,CYAN,true);
            if (draft.settingsColumns==2) label(g,"Экспедиции",left+col+11,top+6,col-7,GOLD,true);
        }
        renderInputs(g,mx,my,pair);
    }

    private void renderReview(GuiGraphics g) {
        if (mode==Mode.REMOVE) {
            var mat=rows().get(editing);
            label(g,(phases()?selectedPhase().label():section(page))+"   /   Удалить ресурс из списка?",x+18,y+h/2-29,w-36,TEXT,true);
            ClientHubReactorCatalog.draw(g,mat.id,mat.icon,x+18,y+h/2-10);
            label(g,mat.name+"  ·  "+mat.id,x+42,y+h/2-6,w-60,CYAN,false);
            label(g,"Изменение вступит в силу после сохранения. Сданный ресурс удалить нельзя.",x+18,y+h/2+17,w-36,GOLD,false);
            return;
        }
        if (mode==Mode.CONTROL) {
            String action=source.options().labels().get(selectedAction);
            label(g,action+"?",x+18,y+h/2-21,w-36,TEXT,true);
            label(g,source.options().status(),x+18,y+h/2-4,w-36,CYAN,false);
            String hint=action.equals("Запустить сезон")?"Сезон начнётся с нуля. Вернуться к сбору демо будет нельзя.":
                    "Изменение вступит в силу для Normal и Expert.";
            label(g,hint,x+18,y+h/2+13,w-36,GOLD,false);
            return;
        }
        if (mode!=Mode.PREVIEW) {
            label(g,"Отменить несохранённые изменения?",x+18,y+h/2-12,w-36,TEXT,true);
            label(g,"Будет сброшено изменений  "+draft.changed.size(),x+18,y+h/2+6,w-36,GOLD,false);
            return;
        }
        label(g,"Подтверждение   ·   "+draft.changed.size()+" изм.   /   Normal  ·  Expert",x+15,top+7,w-30,CYAN,true);
        int stride=(h-108)/ROWS;
        for (int i=0;i<ROWS && offset+i<draft.changed.size();i++) {
            var change=draft.changed.get(offset+i);
            int base=top+23+i*stride,split=w*54/100;
            box(g,x+10,base,w-20,stride-2,0xff11223c);
            label(g,change.title(),x+16,base+stride/2-5,split-19,TEXT,false);
            label(g,change.detail(),x+split,base+stride/2-5,w-split-16,change.remove()?ERR:GREEN,true);
        }
        label(g,"Цели, вес и ярусы обновятся сразу. Бонусы и время — со следующего голосования.",
                x+13,y+h-47,w-26,MUTED,false);
        if (draft.changed.size()>ROWS) label(g,(offset/ROWS+1)+" / "+((draft.changed.size()+ROWS-1)/ROWS),x+w/2-14,y+h-24,31,TEXT,false);
    }

    private final class Action extends AbstractButton {
        final Runnable click;
        final int kind;
        Action(int x,int y,int w,int h,String text,Runnable click,int kind) {
            super(x,y,w,h,Component.literal(text));
            this.click=click;
            this.kind=kind;
        }
        @Override public void onPress() { if (active) click.run(); }
        @Override protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float dt) {
            boolean hover=active && isHoveredOrFocused();
            box(g,getX(),getY(),width,height,!active ? 0xff142339 : kind==1 ? (hover?0xff447fff:0xff2460db)
                    : kind==2?0xff1a3b66:hover?0xff26466d:kind==3?0xff10213a:0xff182f50);
            if (kind==4) {
                var mat=rows().get(first+(getY()-top-31)/row);
                ClientHubReactorCatalog.draw(g,mat.id,mat.icon,getX()+3,getY()+height/2-8);
                if (width<42) return;
                boolean marker=active && (width>=112 || !mat.tag.isEmpty());
                int room=width-(marker?38:27);
                var name=getMessage().copy().withStyle(ClientHubTabFonts.body());
                String title=font.width(name)>room*5/4?font.substrByWidth(name,Math.max(0,room-8)).getString()+"…":name.getString();
                label(g,title,getX()+23,getY()+height/2-4,room,active?TEXT:required(mat)?GOLD:MUTED,false);
                if (marker) label(g,mat.tag.isEmpty()?"›":"#",getX()+width-11,getY()+height/2-4,9,CYAN,false);
                return;
            }
            if (kind==6) {
                var name=getMessage().getString();
                int len=font.width(Component.literal(name).withStyle(ClientHubTabFonts.heading()));
                label(g,name,getX()+Math.max(3,(width-len)/2),getY()+height/2-4,width-6,active?GREEN:MUTED,true);
                return;
            }
            if (kind==5 && active) box(g,getX(),getY(),width,height,hover?0xffab4054:0xff762e45);
            if (kind==2) g.fill(getX()+1,getY()+2,getX()+3,getY()+height-2,CYAN);
            var text=getMessage().getString();
            int len=font.width(Component.literal(text).withStyle(ClientHubTabFonts.body()));
            label(g,text,getX()+(kind>=2?7:Math.max(4,(width-len)/2)),getY()+height/2-4,
                    width-(kind>=2?11:8),!active?MUTED:kind==2?CYAN:TEXT,false);
        }
    }
}
