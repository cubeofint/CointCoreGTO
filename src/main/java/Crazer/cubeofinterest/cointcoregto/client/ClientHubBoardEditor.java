package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubOrbitLift;
import Crazer.cubeofinterest.cointcoregto.HubStationBoard;
import Crazer.cubeofinterest.cointcoregto.HubStationBoard.Pose;
import Crazer.cubeofinterest.cointcoregto.HubStationBoardNetwork.Layout;
import Crazer.cubeofinterest.cointcoregto.HubStationBoardNetwork.Result;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

import static Crazer.cubeofinterest.cointcoregto.HubStationBoard.*;
import static java.lang.Math.*;

/** A narrow tool palette. Nothing is sent to the server until the operator explicitly saves. */
final class ClientHubBoardEditor extends Screen {
    private static final int W=184,H=230,INK=0xffe6f4ff,MUTED=0xffa7bdd3,ICE=0xff55e1ff,WARN=0xffffb279;
    private static final String[] ROWS={"X","Y","Z","Размер","Поворот"};
    private static final int[] STEPS={1,5,10};
    private static final HubStationBoard[] BOARDS=values();
    private final EditBox[] fields=new EditBox[5];
    private final List<Button> controls=new ArrayList<>();
    private Button commit,undo,previous,next;
    private Pose original;
    HubStationBoard selected;
    Pose draft;
    int pending;
    private int x,y,step=1,timeout;
    private boolean right,writing,conflict;
    private String note="",error="";

    ClientHubBoardEditor(Vec3 eye,Vec3 look) {
        super(Component.literal("Редактор табло"));
        double best=Double.POSITIVE_INFINITY;
        for (var id:BOARDS) {
            if (id==REACTOR) continue;
            var delta=ClientHubBoards.center(id).subtract(eye);
            double distance=delta.length();
            double score=distance*(1+4*(1-delta.normalize().dot(look)));
            if (score<best) { best=score; selected=id; }
        }
        right=selected!=EXPERT && selected!=HELIOS;
        original=draft=ClientHubBoards.saved(selected);
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void removed() { ClientHubBoards.closed(this); super.removed(); }

    private int accent() {
        return switch (selected) {
            case EXPERT -> 0xffffa448;
            case HELIOS -> 0xffc7a6ff;
            default -> ICE;
        };
    }

    private Component body(String s) { return Component.literal(s).withStyle(ClientHubTabFonts.body()); }

    private Button button(int l,int t,int w,int h,String label,Runnable press,BooleanSupplier highlighted) {
        var b=new Button(x+l,y+t,w,h,body(label),ignored->press.run(),s->s.get()) {
            @Override protected void renderWidget(GuiGraphics g,int mx,int my,float part) {
                boolean on=highlighted.getAsBoolean();
                int bg=!this.active?0xff152337:on?accent():isHoveredOrFocused()?0xff2e4965:0xff1a314b;
                int fg=!this.active?0xff687f97:on?0xff071625:INK;
                int a=getX(),b=getY();
                g.fill(a,b,a+getWidth(),b+getHeight(),bg);
                var text=getMessage();
                g.drawString(font,text,a+(getWidth()-font.width(text))/2,b+(getHeight()-9)/2,fg,false);
            }
        };
        controls.add(b);
        return addRenderableWidget(b);
    }

    @Override protected void init() {
        controls.clear();
        x=right?width-W-5:5;
        y=(height-H)/2;
        button(150,5,27,15,right?"←":"→",()->{right=!right; rebuildWidgets();},()->false);
        previous=button(7,25,20,19,"<",()->choose(-1),()->false);
        next=button(157,25,20,19,">",()->choose(1),()->false);
        for (int i=0;i<STEPS.length;i++) {
            int k=i;
            button(55+i*41,49,39,16,i==2?"1":"0."+STEPS[i],()->step=k,()->step==k);
        }
        for (int i=0;i<fields.length;i++) {
            int k=i,t=70+21*i;
            button(55,t,19,18,"−",()->adjust(k,-1),()->false);
            button(158,t,19,18,"+",()->adjust(k,1),()->false);
            var input=new EditBox(font,x+81,y+t+5,57,12,body(ROWS[i]));
            input.setBordered(false);
            input.setMaxLength(7);
            input.setTextColor(INK);
            input.setFilter(s->s.matches(k<3?"-?\\d{0,3}([.,]\\d?)?":"-?\\d{0,3}"));
            input.setResponder(s->{ if (!writing) parse(); });
            fields[i]=addRenderableWidget(input);
        }
        button(7,178,81,18,"Сбросить",()->show(Pose.DEFAULT),()->false);
        undo=button(92,178,85,18,"Вернуть",()->choose(0),()->false);
        button(7,202,81,21,"Отменить",this::onClose,()->false);
        commit=button(92,202,85,21,"Сохранить",this::save,()->true);
        show(draft);
    }

    private void choose(int direction) {
        selected=BOARDS[floorMod(selected.ordinal()+direction,BOARDS.length)];
        conflict=false;
        show(original=ClientHubBoards.saved(selected));
    }

    static String decimal(int tenths) {
        return BigDecimal.valueOf(tenths,1).stripTrailingZeros().toPlainString();
    }

    private void show(Pose value) {
        draft=value;
        ClientHubBoards.invalidate();
        writing=true;
        var values=new String[]{decimal(value.x()),decimal(value.y()),decimal(value.z()),
                Integer.toString(value.scale()),Integer.toString(value.yaw())};
        for (int i=0;i<fields.length;i++) fields[i].setValue(values[i]);
        writing=false;
        note=error="";
        refresh();
    }

    private boolean changed() { return !original.equals(draft) || !error.isEmpty(); }

    private boolean offDeck() {
        var target=switch (selected) {
            case HELIOS -> ClientHubRoute.Target.HELIOS;
            case MEMORIAL -> ClientHubRoute.Target.MEMORIAL;
            case OBSERVATORY -> ClientHubRoute.Target.OBSERVATORY;
            default -> null;
        };
        return target!=null && ClientHubRoute.destination(target,draft)<0;
    }

    private void refresh() {
        for (var b:controls) b.active=pending==0;
        for (var input:fields) input.setEditable(pending==0);
        undo.active=pending==0 && (changed() || conflict);
        previous.active=next.active=pending==0 && !changed() && !conflict;
        commit.active=pending==0 && !conflict && error.isEmpty() && changed();
    }

    static int parse(String value,boolean axis) {
        var number=new BigDecimal(value.replace(',','.'));
        return (axis?number.movePointRight(1):number).intValueExact();
    }

    private void parse() {
        note=error="";
        try {
            int[] p=new int[5];
            for (int i=0;i<5;i++) p[i]=parse(fields[i].getValue(),i<3);
            if (p[3]<25 || p[3]>300) error="Размер от 25 до 300%";
            else if (abs(p[4])>360) error="Угол от −360 до 360°";
            else {
                var value=new Pose(p[0],p[1],p[2],p[3],floorMod(p[4]+180,360)-180);
                if (!selected.accepts(value)) error="За границами площадки";
                else {
                    draft=value;
                    ClientHubBoards.invalidate();
                    if (offDeck()) note="Вне маршрутов палубы";
                }
            }
        } catch (NumberFormatException | ArithmeticException e) {
            error="Введите число";
        } catch (IllegalArgumentException e) {
            error="За границами станции";
        }
        refresh();
    }

    private void adjust(int row,int direction) {
        if (pending!=0) return;
        int[] p={draft.x(),draft.y(),draft.z(),draft.scale(),draft.yaw()};
        int delta=direction*(row<3?STEPS[step]:step==0?1:step==1?5:10);
        p[row]+=delta;
        if (row==3) p[row]=max(25,min(300,p[row]));
        if (row==4) p[row]=floorMod(p[row]+180,360)-180;
        fields[row].setValue(row<3?decimal(p[row]):Integer.toString(p[row]));
    }

    @Override public boolean mouseScrolled(double mx,double my,double delta) {
        if (mx>=x && mx<x+W && my>=y+70 && my<y+175) {
            adjust((int)(my-y-70)/21,delta>0?1:-1);
            return true;
        }
        return super.mouseScrolled(mx,my,delta);
    }

    private void save() {
        if (!commit.active) return;
        pending=ClientHubBoards.save(selected,original,draft);
        timeout=200;
        refresh();
    }

    void receive(Layout msg) {
        if (pending!=0 && msg.token()==pending) {
            pending=0;
            choose(0);
            note=msg.result()==Result.SAVED?"Сохранено на станции":"Данные обновлены";
        } else if (pending==0 && !original.equals(ClientHubBoards.saved(selected))) {
            if (changed()) conflict=true;
            else choose(0);
        }
        refresh();
    }

    @Override public void tick() {
        if (minecraft.player==null || !minecraft.player.isAlive() || !HubOrbitLift.station(minecraft.level)) {
            onClose();
            return;
        }
        for (var input:fields) input.tick();
        if (pending!=0 && --timeout<=0) {
            pending=0;
            note="Нет ответа от хаба";
            refresh();
        }
    }

    private void label(GuiGraphics g,String text,int l,int t,int color) {
        g.drawString(font,body(text),x+l,y+t,color,false);
    }

    @Override public void render(GuiGraphics g,int mx,int my,float partial) {
        g.fill(x-1,y-1,x+W+1,y+H+1,0xff354b65);
        g.fill(x,y,x+W,y+H,0xf5081323);
        g.fill(x,y,x+3,y+20,accent());
        g.drawString(font,Component.literal("Табло").withStyle(ClientHubTabFonts.heading()),x+8,y+8,INK,false);
        label(g,(selected.ordinal()+1)+" / "+BOARDS.length,48,8,MUTED);
        label(g,right?"Влево":"Вправо",102,8,MUTED);
        g.fill(x+29,y+25,x+155,y+44,0xff11253b);
        var title=body(selected.title);
        g.drawString(font,title,x+(W-font.width(title))/2,y+30,accent(),false);
        label(g,"Шаг",8,53,MUTED);
        for (int i=0;i<fields.length;i++) {
            int t=70+21*i;
            label(g,ROWS[i],8,t+5,i<3?accent():INK);
            g.fill(x+76,y+t,x+156,y+t+18,0xff11243a);
            if (fields[i].isFocused()) g.fill(x+76,y+t+17,x+156,y+t+18,accent());
            label(g,i==3?"%":i==4?"°":"",142,t+5,MUTED);
        }
        String status=conflict?"Изменено. Жми «Вернуть»":pending!=0?"Сохраняю…":
                !error.isEmpty()?error:!note.isEmpty()?note:changed()?"Предпросмотр · только вы":"X Y Z · смещение в блоках";
        int color=conflict || !error.isEmpty() || note.startsWith("Вне") || note.startsWith("Нет")?WARN:!note.isEmpty()?0xff6cedbc:MUTED;
        var message=body(status);
        int sy=y>=18?y-17:y+H+2;
        if (sy+16>height || sy<0) {
            int w=font.width(message)+12;
            int sx=right?x-w-3:x+W+3;
            g.fill(sx,y,sx+w,y+16,0xef071322);
            g.drawString(font,message,sx+6,y+4,color,false);
        } else {
            g.fill(x,sy,x+W,sy+16,0xef071322);
            g.drawString(font,message,x+7,sy+4,color,false);
        }
        super.render(g,mx,my,partial);
    }
}
