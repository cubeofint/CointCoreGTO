package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubResonanceNetwork;
import Crazer.cubeofinterest.cointcoregto.HubResonanceRules;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.HubResonanceRules.STEPS;
import static Crazer.cubeofinterest.cointcoregto.client.ClientHubReactor.box;

/** The schedule is shared by the two game nodes. Crystal targets remain in the phase editor. */
public final class ClientHubResonanceSettings extends Screen {
    private static final int TEXT=0xffeef5ff, MUTED=0xffa4bad5, CYAN=0xff73e7ff, LILAC=0xffc7adff,
            BORDER=0xff294566, ERROR=0xffff9e95;
    private final Connection origin=ClientHub.connection();
    private final Screen parent;
    private final long revision;
    private final HubResonanceRules original;
    private final List<EditBox> fields=new ArrayList<>();
    private final String[] factors=new String[STEPS.size()];
    private String times, minutes, error;
    private HubResonanceRules candidate;
    private AbstractButton save;
    private int x,y,w,h,split,steps;

    public static void open(long revision, HubResonanceRules rules) {
        var mc=Minecraft.getInstance();
        if (mc.player==null || ClientHub.connection()==null) return;
        mc.setScreen(new ClientHubResonanceSettings(mc.screen instanceof ClientHubReactorAdmin ? mc.screen : null,
                revision,rules));
    }

    private ClientHubResonanceSettings(Screen parent,long revision,HubResonanceRules rules) {
        super(Component.literal("Резонанс Умбры"));
        this.parent=parent;
        this.revision=revision;
        original=rules;
        load(rules);
    }

    private void load(HubResonanceRules rules) {
        times=rules.times();
        minutes=Integer.toString(rules.minutes());
        for (int i=0;i<factors.length;i++) factors[i]=HubResonanceRules.factorLabel(rules.tenths().get(i));
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { minecraft.setScreen(origin==ClientHub.connection()?parent:null); }

    @Override public void tick() {
        if (origin!=ClientHub.connection() || !origin.isConnected()) {
            minecraft.setScreen(null);
            return;
        }
        fields.forEach(EditBox::tick);
    }

    private void validateDraft() {
        try {
            for (int i=0;i<factors.length;i++) {
                if (!factors[i].matches("[0-9]{1,2}([.,][0-9])?"))
                    throw new IllegalArgumentException("Проверьте множитель для порога "+STEPS.get(i)+". Допустим один знак после запятой.");
            }
            candidate=HubResonanceRules.parse(times,minutes,String.join(" ",factors));
            error="";
        } catch (IllegalArgumentException ex) {
            candidate=null;
            error=ex.getMessage();
        }
        save.active=candidate!=null && !candidate.equals(original);
    }

    private void save() {
        if (save.active && origin==ClientHub.connection() && origin.isConnected()) {
            HubResonanceNetwork.save(revision,candidate);
            onClose();
        }
    }

    @Override protected void init() {
        fields.clear();
        w=Math.min(446,width-12);
        h=Math.min(258,height-10);
        x=(width-w)/2;
        y=(height-h)/2;
        split=x+w-88;
        steps=y+86+(h-230)/3;
        field(x+12,y+49,split-x-19,"Начала по МСК",times,64,v->times=v);
        field(split,y+49,76,"Длительность в минутах",minutes,6,v->minutes=v);
        for (int i=0;i<factors.length;i++) {
            int index=i;
            field(column(i),steps+30,column(i+1)-column(i)-5,"Множитель от "+STEPS.get(i)+" участников",
                    factors[i],6,v->factors[index]=v);
        }
        button(x+12,96,"По умолчанию",false,()->{load(HubResonanceRules.DEFAULT);rebuildWidgets();});
        button(x+w-176,70,"Отмена",false,this::onClose);
        save=button(x+w-100,88,"Сохранить",true,this::save);
        validateDraft();
    }

    private int column(int i) { return x+12+(w-19)*i/STEPS.size(); }

    private void field(int l,int top,int width,String name,String value,int max,java.util.function.Consumer<String> edit) {
        var input=new EditBox(font,l+5,top+6,width-10,11,Component.literal(name));
        input.setBordered(false);
        input.setMaxLength(max);
        input.setTextColor(TEXT);
        input.setValue(value);
        input.setResponder(s->{edit.accept(s);validateDraft();});
        fields.add(addRenderableWidget(input));
    }

    private AbstractButton button(int left,int width,String name,boolean primary,Runnable action) {
        return addRenderableWidget(new AbstractButton(left,y+h-31,width,21,Component.literal(name)) {
            @Override public void onPress() { if (active) action.run(); }
            @Override protected void updateWidgetNarration(NarrationElementOutput output) { defaultButtonNarrationText(output); }
            @Override protected void renderWidget(GuiGraphics g,int mx,int my,float dt) {
                boolean hover=isHoveredOrFocused();
                box(g,getX(),getY(),getWidth(),getHeight(),!active?0xff15263e
                        :primary?(hover?0xff447fff:0xff2460db):(hover?0xff26466d:0xff182f50));
                label(g,name,getX()+3,getY()+6,getWidth()-6,active?TEXT:MUTED,true,false);
            }
        });
    }

    private void label(GuiGraphics g,String text,int l,int top,int area,int tint,boolean center,boolean bold) {
        var c=Component.literal(text).withStyle(bold ? ClientHubTabFonts.heading() : ClientHubTabFonts.body());
        int len=font.width(c);
        float scale=Math.min(1f,(float)area/Math.max(1,len));
        g.pose().pushPose();
        g.pose().translate(l+(center?(area-len*scale)/2:0),top+4-4*scale,0);
        g.pose().scale(scale,scale,1);
        g.drawString(font,c,0,0,tint,false);
        g.pose().popPose();
    }

    @Override public void render(GuiGraphics g,int mx,int my,float dt) {
        renderBackground(g);
        box(g,x,y,w,h,BORDER);
        box(g,x+1,y+1,w-2,h-2,0xff081323);
        int l=x+12,span=w-24;
        label(g,title.getString(),l,y+11,span-94,TEXT,false,true);
        label(g,"Версия "+revision,x+w-100,y+11,88,MUTED,true,false);
        g.fill(l,y+27,l+span,y+28,BORDER);
        label(g,"Начала по МСК",l,y+36,span-84,CYAN,false,true);
        label(g,"Минут",split,y+36,76,CYAN,false,true);
        label(g,"До 6 открытий в сутки через пробел. Длительность от 1 до 120 минут.",l,y+73,span,MUTED,false,false);
        label(g,"Множитель добычи по числу активных игроков",l,steps+3,span,LILAC,false,true);
        for (int i=0;i<factors.length;i++)
            label(g,STEPS.get(i)+"+",column(i),steps+17,column(i+1)-column(i)-5,MUTED,true,false);
        for (var field:fields) {
            int a=field.getX()-5,b=field.getY()-6,c=field.getWidth()+10;
            box(g,a,b,c,20,field.isFocused()?CYAN:BORDER);
            box(g,a+1,b+1,c-2,18,0xff10213a);
        }
        label(g,"Цель по кристаллам задаётся в смете каждого этапа.",l,steps+58,span,TEXT,false,false);
        label(g,"Излишки не переносятся. Демо запускается вручную.",l,steps+71,span,MUTED,false,false);
        if (!error.isEmpty()) label(g,error,l,y+h-49,span,ERROR,false,false);
        else g.fill(l,y+h-43,l+span,y+h-42,BORDER);
        super.render(g,mx,my,dt);
    }
}
