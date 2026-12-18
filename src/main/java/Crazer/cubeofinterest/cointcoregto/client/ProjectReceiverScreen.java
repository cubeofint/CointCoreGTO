package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorMaterial;
import Crazer.cubeofinterest.cointcoregto.ProjectReceiverNetwork;
import Crazer.cubeofinterest.cointcoregto.industry.ZenithProjection;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;

import Crazer.cubeofinterest.cointcoregto.ZenithTier;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

import static Crazer.cubeofinterest.cointcoregto.ProjectReceiverNetwork.*;
import static Crazer.cubeofinterest.cointcoregto.client.TravelUi.*;

public final class ProjectReceiverScreen extends Screen {
    private final Connection connection;
    private final Panel data;
    private final List<ClientHubReactorCatalog.Entry> entries;
    private final LinkedHashMap<Integer,Load> freight=new LinkedHashMap<>();
    private int x,y,w,h,first,rows,index,timeout,flight,refreshAfterDebit,reviewPage;
    private boolean automatic, reviewing, modules, returning, cancelling, layered, edited;
    private String amount="", rate="";
    private EditBox input, rateInput;
    private Control add, review, remove;

    private ProjectReceiverScreen(Connection connection,Panel data) {
        super(Component.translatable("gui.cointcoregto.zenith"));
        this.connection=connection;
        this.data=data;
        this.layered=ZenithProjection.layered(data.pos());
        this.flight=data.flightTicks();
        entries=data.running() ? data.manifest().lines().stream().map(l->ClientHubReactorCatalog.entry(l.id())).toList()
                : data.rows().stream().map(r->ClientHubReactorCatalog.entry(r.id())).toList();
        index=0;
        for (int i=0;i<data.rows().size();i++) {
            Row row=data.rows().get(i);
            if (!row.locked(data.tier()) && row.limit()>0) {index=i;break;}
        }
    }

    public static void receive(Connection source,Panel data) {
        var mc=Minecraft.getInstance();
        if (mc.getConnection()==null || source!=mc.getConnection().getConnection() || mc.player==null
                || !data.pos().closerToCenterThan(mc.player.position(),7)
                || mc.screen!=null && !(mc.screen instanceof ProjectReceiverScreen)) return;
        // A late refresh must not reopen a closed screen or replace a newer quote.
        if (data.replyTo()!=null && (!(mc.screen instanceof ProjectReceiverScreen current)
                || !current.data.token().equals(data.replyTo()) || current.timeout==0)) return;
        var screen=new ProjectReceiverScreen(source,data);
        if (mc.screen instanceof ProjectReceiverScreen old && old.data.pos().equals(data.pos())
                && old.data.running() && data.running()) screen.reviewPage=old.reviewPage;
        if (data.running() && data.flightTicks()==0 && data.manifest().state()!=State.PAUSED) screen.refreshAfterDebit=60;
        // SQL acceptance and AE2's cached stock both lag the initial reply. Refresh once after either operation.
        if (mc.screen instanceof ProjectReceiverScreen old && old.data.pos().equals(data.pos())
                && old.timeout>0) {
            if (old.reviewing && data.flightTicks()>0 && data.notice().startsWith("На проверке")) {
                // Clear the view for liftoff. The server confirms actual credit separately.
                mc.setScreen(null);
                mc.player.displayClientMessage(Component.literal("Зенит · "+data.notice()),true);
                return;
            }
            if (data.canSend() && !old.freight.isEmpty() && data.tier()==old.data.tier()
                    && data.title().equals(old.data.title()) && data.side()==old.data.side()
                    && (!old.automatic || data.owner())) {
                // A stale quote can only refill the editor. It never submits the new token automatically.
                screen.automatic=old.automatic;
                for (var load:old.freight.values()) {
                    int i=load.index();
                    if (i>=data.rows().size()) continue;
                    Row before=old.data.rows().get(i),after=data.rows().get(i);
                    if (before.id().equals(after.id()) && before.cargo()==after.cargo() && before.weight()==after.weight()
                            && before.minTier()==after.minTier() && !after.locked(data.tier())
                            && load.amount()<=after.left() && load.perFlight()<=after.stock()) {
                        if (data.tier().slots()==1) screen.amount=Integer.toString(load.amount());
                        else screen.freight.put(i,load);
                    }
                }
            }
            if (old.returning && data.side()>=0) screen.refreshAfterDebit=20;
            else if (old.reviewing && !data.canSend()) screen.refreshAfterDebit=60;
        }
        if (mc.screen instanceof ProjectReceiverScreen old && old.data.pos().equals(data.pos())
                && old.index<data.rows().size() && old.index<old.data.rows().size()
                && old.data.rows().get(old.index).id().equals(data.rows().get(old.index).id())) screen.index=old.index;
        mc.setScreen(screen);
    }

    private Row selected() { return data.rows().get(index); }
    private long massExcept(int skip) {
        long total=0;
        for (var load:freight.values()) {
            if (load.index()==skip) continue;
            var row=data.rows().get(load.index());
            total+=ZenithTier.mass(row.id(),row.weight(),load.perFlight());
        }
        return total;
    }

    private long draftMass() {
        if (amount.isBlank() && rate.isBlank()) return massExcept(-1);
        int per=automatic ? (rate.isBlank()?Math.min(parse(amount),capacity()):parse(rate)) : parse(amount);
        return massExcept(index)+ZenithTier.mass(selected().id(),selected().weight(),per);
    }

    private int capacity() {
        var row=selected();
        if (row.locked(data.tier())) return 0;
        return Math.min(row.limit(),data.tier().loadLimit(row.id(),row.weight(),massExcept(index)));
    }
    private int totalLimit() { return automatic ? selected().left() : capacity(); }
    private static int parse(String value) {
        try { return HubReactorMaterial.quantity(value); }
        catch (IllegalArgumentException ex) { return 0; }
    }

    private Load draft() {
        if (entries.isEmpty() || data.running() || selected().locked(data.tier())) return null;
        int n=parse(amount);
        if (n<1 || n>totalLimit()) return null;
        int per=automatic && !rate.isBlank()?parse(rate):Math.min(n,capacity());
        if (per<1 || per>capacity() || per>n) return null;
        if (!freight.containsKey(index) && freight.size()>=data.tier().slots()) return null;
        for (int other:freight.keySet()) if (other!=index && data.rows().get(other).id().equals(selected().id())) return null;
        return new Load(index,n,per);
    }
    private void select(int i) {
        edited=true;
        index=i;
        var line=freight.get(i);
        amount=line==null?"":Integer.toString(line.amount());
        rate=!automatic || line==null?"":Integer.toString(line.perFlight());
        rebuildWidgets();
    }
    private void updateButtons() {
        if (review==null) return;
        var line=draft();
        boolean valid=data.canSend() && line!=null;
        if (add!=null) add.active=valid && !line.equals(freight.get(index));
        if (remove!=null) remove.active=freight.containsKey(index);
        review.active=data.canSend() && (amount.isBlank() && rate.isBlank() ? !freight.isEmpty() : valid);
    }
    private void checkOrder() {
        var line=draft();
        if (line!=null) freight.put(index,line);
        if (freight.isEmpty() || massExcept(-1)>data.tier().payload()) return;
        reviewing=true;
        reviewPage=0;
        rebuildWidgets();
    }

    private Control button(String text,int l,int top,int width,boolean bright,Runnable press) {
        return addRenderableWidget(new Control(Component.literal(text),l,top,width,bright,()->{
            if (timeout==0) press.run();
        }));
    }
    private void send(int row,int n) {
        if (timeout!=0) return;
        timeout=100;
        ProjectReceiverNetwork.request(data,row,n);
    }
    private void back() {
        // Single-slot tiers have no remove button. Their editable amount is the entire draft.
        if (reviewing && data.tier().slots()==1) freight.clear();
        cancelling=returning=reviewing=modules=false;
        rebuildWidgets();
    }
    @Override public void onClose() {
        if ((cancelling || returning || reviewing || modules) && timeout==0) back();
        else super.onClose();
    }
    @Override public void tick() {
        if (minecraft.getConnection()==null || minecraft.getConnection().getConnection()!=connection ||
                minecraft.player==null || !data.pos().closerToCenterThan(minecraft.player.position(),7)) super.onClose();
        if (minecraft.screen!=this) return;
        if (flight>0 && --flight==0) refreshAfterDebit=3;
        if (refreshAfterDebit>0 && timeout==0 && !returning && !reviewing && !cancelling
                && !modules && freight.isEmpty() && amount.isEmpty() && --refreshAfterDebit==0) send(REFRESH,0);
        if (input!=null) input.tick();
        if (rateInput!=null) rateInput.tick();
        if (timeout>0 && --timeout==0) super.onClose();
    }
    @Override public boolean isPauseScreen() { return false; }
    private EditBox field(int left,int width,String hint,String value,boolean total) {
        var field=new EditBox(font,left,y+h-31,width,18,Component.literal(hint));
        field.setMaxLength(24);
        field.setHint(Component.literal(hint));
        field.setValue(value);
        field.setResponder(s->{edited=true;if(total) amount=s; else rate=s;updateButtons();});
        addRenderableWidget(field);
        return field;
    }
    @Override protected void init() {
        w=Math.min(width-10,536);
        rows=Math.min(7,Math.max(1,(height-172)/26));
        h=modules?Math.min(height-10,322):160+26*rows;
        x=(width-w)/2;
        y=(height-h)/2;
        int right=x+w-12,base=y+h-32;
        input=rateInput=null;
        add=review=remove=null;
        button("×",right-22,y+9,22,false,this::onClose);
        if (modules || reviewing || returning || cancelling) {
            button("Назад",x+12,base,68,false,this::back);
            if (modules) {
                boolean showing=ZenithProjection.showing(data.pos());
                if (showing || data.tier()!=ZenithTier.MAX && !data.upgrade().isBlank()) {
                    String label=showing?"Скрыть проекцию":"Проекция "+ZenithTier.at(data.tier().ordinal()+1).label();
                    var project=button(label,right-143,y+9,117,true,()->{
                        if (ZenithProjection.toggle(data,layered) && !showing && freight.isEmpty()
                                && amount.isBlank() && rate.isBlank()) super.onClose();
                        else rebuildWidgets();
                    });
                    project.setTooltip(Tooltip.create(Component.literal("Видно только тебе. Голубой — недостающий блок, золотой — ядро, красный — ошибка. Зелёный — блок в руке.")));
                    var mode=button(layered?"Слой за слоем":"Весь ярус",right-117,base,117,false,()->{
                        layered=!layered;
                        ZenithProjection.setLayered(data.pos(),layered);
                        rebuildWidgets();
                    });
                    mode.setTooltip(Tooltip.create(Component.literal("Слой за слоем показывает нижний незавершённый слой каждой башни. Нажми для переключения.")));
                }
                return;
            }
            if (cancelling) {
                button("Отменить серию",right-130,base,130,true,()->send(STOP,0));
                return;
            }
            if (returning) {
                button("Вернуть в МЭ",right-122,base,122,true,()->send(RETURN,0));
                return;
            }
            reviewPage=Math.min(reviewPage,(freight.size()-1)/rows);
            if (freight.size()>rows) {
                button("‹",x+88,base,21,false,()->{reviewPage--;rebuildWidgets();}).active=reviewPage>0;
                button("›",x+112,base,21,false,()->{reviewPage++;rebuildWidgets();}).active=(reviewPage+1)*rows<freight.size();
            }
            button(automatic?"Запустить серию":"Запустить рейс",right-127,base,127,true,()->{
                timeout=100;
                ProjectReceiverNetwork.launch(data,List.copyOf(freight.values()),automatic);
            });
            return;
        }
        button("Модули",right-160,y+9,62,false,()->{modules=true;rebuildWidgets();});
        button("Обновить",right-94,y+9,68,false,()->send(REFRESH,0)).active=freight.isEmpty();
        if (data.running()) {
            seriesButtons(right,base);
            return;
        }
        if (index<first || index>=first+rows) first=index/rows*rows;
        int end=Math.min(entries.size(),first+rows);
        for (int i=first;i<end;i++) addRenderableWidget(new Line(i));
        if (entries.size()>rows) {
            button("‹",x+12,base-26,21,false,()->turn(-1)).active=first>0;
            button("›",x+80,base-26,21,false,()->turn(1)).active=end<entries.size();
        }
        if (!data.refund().isEmpty()) {
            button("Вернуть остаток",right-124,base,124,true,()->{returning=true;rebuildWidgets();});
        } else if (data.canSend() && !entries.isEmpty()) {
            if (selected().locked(data.tier())) {
                var required=ZenithTier.at(selected().minTier());
                var unlock=button("Как открыть "+required.label(),x+12,base,136,true,()->{modules=true;rebuildWidgets();});
                unlock.setTooltip(Tooltip.create(Component.literal(ZenithTier.upgradeHint(selected().minTier())
                        +"\nСобирай ярусы снизу вверх. В «Модулях» есть проекция следующего яруса.")));
                if (!freight.isEmpty()) review=button("К отправке",right-81,base,81,true,this::checkOrder);
                return;
            }
            boolean multi=data.tier().slots()>1;
            if (data.owner() && data.tier().automatic()) {
                var toggle=button(automatic?"Серия ✓":"Серия",right-68,base-26,68,automatic,()->{
                    automatic=!automatic;
                    rate="";
                    rebuildWidgets();
                });
                toggle.active=freight.isEmpty();
                toggle.setTooltip(Tooltip.create(Component.literal("Серия рейсов до общего лимита. Только для владельца онлайн.\nДля смены режима очисти список.")));
            }
            int controls=multi?187:133;
            int width=w-24-controls;
            input=field(x+12,automatic?width/2-2:width,automatic?"Всего":"Кол-во",amount,true);
            if (automatic) rateInput=field(x+12+width/2+2,width/2-2,"За рейс",rate,false);
            button("Макс.",right-controls+4,base,44,false,()->{
                input.setValue(Integer.toString(totalLimit()));
                if (automatic) rateInput.setValue(Integer.toString(capacity()));
            }).active=capacity()>0;
            if (multi) {
                add=button("+",right-135,base,23,false,()->{freight.put(index,draft());select(index);});
                add.setTooltip(Tooltip.create(Component.literal("Добавить или обновить груз")));
                remove=button("−",right-108,base,23,false,()->{freight.remove(index);select(index);});
                remove.setTooltip(Tooltip.create(Component.literal("Убрать груз из списка")));
            }
            review=button("К отправке",right-81,base,81,true,this::checkOrder);
            updateButtons();
        }
    }

    private void turn(int by) {
        int n=first+by*rows;
        if (n>=0 && n<entries.size() && timeout==0) {first=n;select(n);}
    }
    @Override public boolean mouseScrolled(double mx,double my,double delta) {
        if (!modules && !returning && !cancelling && timeout==0 && delta!=0) {
            int by=delta>0?-1:1;
            if (reviewing || data.running()) {
                int count=reviewing?freight.size():entries.size();
                reviewPage=Math.max(0,Math.min((count-1)/rows,reviewPage+by));
                rebuildWidgets();
            } else turn(by);
            return true;
        }
        return false;
    }
    private static String num(long n) { return String.format(Locale.ROOT,"%,d",n).replace(',',' '); }

    private void weightBar(GuiGraphics g, ZenithTier tier, long mass) {
        int top=y+h-89, right=x+w-12;
        String units=num(mass/1000);
        if (mass%1000!=0) units+=","+Long.toString(1000+mass%1000).substring(1).replaceFirst("0+$","");
        boolean over=mass>tier.payload();
        int color=over?0xffff7979:mass==tier.payload()?GOLD:GREEN;
        String label=(over?"Перегруз":"Вес рейса")+"  "+units+" / "+num(tier.items());
        int start=x+12+bodyWidth(font,label)+12;
        text(g,label,x+12,top,w-24,color);
        if (start+16>right) return;
        g.fill(start,top+2,right,top+6,0xff26466b);
        g.fill(start,top+2,start+(int)((right-start)*Math.min(mass,tier.payload())/tier.payload()),top+6,color);
    }
    private void text(GuiGraphics g,String value,int x,int y,int width,int color) {
        shortened(g,font,Component.literal(value),x,y,width,color);
    }

    private void seriesButtons(int right,int base) {
        var manifest=data.manifest();
        int last=(manifest.lines().size()-1)/rows;
        reviewPage=Math.min(reviewPage,last);
        if (last>0) {
            button("‹",x+12,base-26,21,false,()->{reviewPage--;rebuildWidgets();}).active=reviewPage>0;
            button("›",x+80,base-26,21,false,()->{reviewPage++;rebuildWidgets();}).active=reviewPage<last;
        }
        if (!data.owner() && data.refund().isEmpty()) return;
        if (!data.refund().isEmpty()) {
            button("Вернуть остаток",right-137,base,137,true,()->{returning=true;rebuildWidgets();});
        } else {
            var action=button(manifest.paused()?"Продолжить":"Пауза",right-115,base,115,true,
                    ()->send(manifest.paused()?RESUME:PAUSE,0));
            action.active=manifest.state()!=State.BLOCKED;
            action.setTooltip(Tooltip.create(Component.literal(manifest.state()==State.BLOCKED ? data.notice()
                    : manifest.paused()?"Разрешить списание показанного остатка из подключённой МЭ-сети."
                    :"Прекратить следующие списания и сохранить остаток серии.")));
        }
        if (data.owner()) button("Отменить серию",x+12,base,123,false,()->{cancelling=true;rebuildWidgets();});
    }

    private void drawSeries(GuiGraphics g,int right,int base) {
        var manifest=data.manifest();
        int col=Math.min(117,(w-32)/3);
        String status=switch (manifest.state()) {
            case ACTIVE -> "Серия";
            case WAITING -> "Ожидание";
            case PAUSED, BLOCKED -> "Пауза";
        };
        text(g,status+" · "+manifest.lines().size()+" поз.",x+15,y+48,w-31-2*col,manifest.paused()?GOLD:GREEN);
        text(g,"Остаток",right-2*col,y+48,col,BLUE);
        text(g,"За рейс",right-col,y+48,col,GOLD);
        int start=reviewPage*rows;
        for (int i=start;i<Math.min(start+rows,manifest.lines().size());i++) {
            var pending=manifest.lines().get(i);
            var entry=entries.get(i);
            int top=y+61+(i-start)*26;
            card(g,x+12,top,w-24,24,false,false);
            ClientHubReactorCatalog.draw(g,pending.id(),entry.stack(),x+17,top+4);
            String units=HubReactorMaterial.liquid(pending.id())?" мБ":" шт.";
            drawName(g,entry.name(),x+38,top,w-56-2*col,pending.minTier(),TEXT);
            text(g,num(pending.left())+units,right-2*col,top+8,col-4,BLUE);
            text(g,num(pending.rate())+units,right-col,top+8,col-4,GOLD);
        }
        long mass=0;
        for (var p:manifest.lines()) mass+=ZenithTier.mass(p.id(),p.weight(),p.rate());
        weightBar(g,manifest.tier(),mass);
        int last=(manifest.lines().size()-1)/rows;
        if (last>0) text(g,(reviewPage+1)+" / "+(last+1),x+38,base-20,40,TEXT);
        int margin=last>0?107:12;
        String note=manifest.paused() || flight==0 ? data.notice() : notice();
        if (timeout>0) note="Ожидание ответа…";
        text(g,note,x+margin,base-20,w-margin-12,manifest.paused()?GOLD:BLUE);
        if (!data.owner()) text(g,"Управление серией доступно владельцу.",x+12,base+6,w-(data.refund().isEmpty()?24:158),MUTED);
        else if (w>=412) text(g,"Мин. рейсов · "+num(manifest.flights()),x+146,base+6,w-298,MUTED);
    }

    private void drawModules(GuiGraphics g) {
        int step=Math.min(21,(h-107)/9);
        int right=x+w-12;
        int needed=!data.rows().isEmpty() && selected().locked(data.tier()) ? selected().minTier() : -1;
        text(g,"Ярусы",x+14,y+46,50,MUTED);
        text(g,"Грузов",x+67,y+46,48,MUTED);
        text(g,"Вес рейса",x+118,y+46,67,MUTED);
        text(g,"мБ",x+190,y+46,60,MUTED);
        text(g,"Рейс",right-39,y+46,39,MUTED);
        for (var t:ZenithTier.values()) {
            int yy=y+58+t.ordinal()*step;
            boolean ready=t.ordinal()<=data.tier().ordinal();
            int color=0xff000000|t.color();
            boolean target=t.ordinal()==needed;
            g.fill(x+12,yy,right,yy+step-1,target?0xff493821:t==data.tier()?0xff1a3862:ready?0xff122841:0xff0f1c2f);
            g.fill(x+12,yy,x+15,yy+step-1,target?GOLD:ready?color:0xff3f536b);
            int top=yy+(step-9)/2;
            text(g,(target?"› ":"")+t.label(),x+20,top,45,target?GOLD:color);
            text(g,Integer.toString(t.slots()),x+67,top,43,TEXT);
            text(g,num(t.items()),x+118,top,67,TEXT);
            text(g,num(t.fluid()),x+190,top,w-248,BLUE);
            if (target && w>470) text(g,"Для груза",right-157,top,58,GOLD);
            if (w>380 && t.automatic()) text(g,"Серии",right-98,top,56,GREEN);
            text(g,t.ticks()/20+" с",right-39,top,39,GOLD);
        }
        String hint=data.tier()==ZenithTier.MAX ? "Все ярусы собраны"
                : data.upgrade().isBlank() ? "Проверь конструкцию «Зенита»" : data.upgrade();
        text(g,hint,x+12,y+h-47,w-24,GOLD);
        String terminal=data.tier()==ZenithTier.MAX ? "Полная схема · EMI P:1"
                : "Терминал · модуль " + (data.tier().ordinal()+1);
        text(g,terminal,x+89,y+h-26,w-224,MUTED);
    }

    private void drawReview(GuiGraphics g) {
        int right=x+w-12;
        text(g,automatic?"Серия · всего / за рейс":"Списание из МЭ-сети",x+12,y+49,w-110,GOLD);
        text(g,(reviewPage+1)+" / "+((freight.size()+rows-1)/rows),right-50,y+49,50,MUTED);
        int i=-1;
        for (var load:freight.values()) {
            i++;
            if (i/rows!=reviewPage) continue;
            var row=data.rows().get(load.index());
            var entry=entries.get(load.index());
            int top=y+64+i%rows*26;
            card(g,x+12,top,w-24,24,true,false);
            ClientHubReactorCatalog.draw(g,row.id(),entry.stack(),x+17,top+4);
            var count=num(load.amount())+(automatic?" / "+num(load.perFlight()):"")+row.unit();
            int col=Math.min(w-102,bodyWidth(font,count)+16);
            drawName(g,(row.cargo()?"↗ ":"")+entry.name(),x+39,top,w-56-col,row.minTier(),TEXT);
            text(g,count,right-col,top+8,col-4,BLUE);
        }
        weightBar(g,data.tier(),massExcept(-1));
        text(g,automatic?"Отправка, пока ты онлайн в этом мире и порт загружен.":"Принятый груз зачисляется после проверки.",x+12,y+h-72,w-24,MUTED);
        text(g,automatic?"Пауза при выходе. Продолжить можно вручную.":"Подтверди списание  ·  "+freight.size()+" поз.",x+12,y+h-56,w-24,GOLD);
    }

    private String notice() {
        if (timeout>0) return "Ожидание ответа…";
        if (!data.refund().isEmpty()) return "К возврату  ·  "+num(data.units())+(HubReactorMaterial.liquid(data.refund())?" мБ":" шт.");
        if (flight>0) {
            int age=600-600*flight/data.tier().ticks();
            String phase=age<60?"Подготовка":age<200?"Погрузка":age<280?"Зарядка колец":
                    age<460?"Подъём":age<540?"На орбите":"Возврат платформы";
            return phase+"  ·  до нового рейса "+((flight+19)/20)+" с";
        }
        if (data.running()) return "Ожидание следующего рейса";
        if (!data.canSend() || entries.isEmpty() || !edited && !data.notice().isEmpty()) return data.notice();
        if (selected().locked(data.tier())) return ZenithTier.upgradeHint(selected().minTier());
        var q=selected().quota();
        if (q!=null && q.changed()) return q.status();
        if (q!=null && q.left()==0) return "Квота сдана · завтра "+q.tomorrow()+"% с 00:00 МСК";
        if (selected().left()==0) return "Материал собран.";
        if (selected().stock()>0 && capacity()==0) return "Нет места по весу. Уменьши другой груз.";
        if (draftMass()>data.tier().payload()) return "По весу до "+num(capacity())+selected().unit()+" за рейс";
        if (selected().stock()==0) return "Ресурса нет в МЭ-сети.";
        if (!freight.containsKey(index) && freight.size()>=data.tier().slots()) return "Список заполнен.";
        if (q!=null && amount.isBlank()) return q.status();
        if (parse(amount)>totalLimit()) return "Доступно до "+num(totalLimit())+selected().unit();
        if ((!amount.isBlank() || !rate.isBlank()) && draft()==null) return "Проверь лимит, количество и повторы.";
        return (automatic?"Всего / за рейс":"За рейс")+"  ·  до "+num(capacity())+selected().unit();
    }

    @Override public void render(GuiGraphics g,int mx,int my,float delta) {
        renderBackground(g);
        panel(g,x,y,w,h);
        int right=x+w-12,base=y+h-32;
        var tier=data.tier();
        int accent=0xff000000|tier.color();
        text(g,"Зенит  /  "+tier.label()+"   ·   "+tier.ordinal()+"/8",x+13,y+10,w-192,accent);
        text(g,(data.side()==0?"Normal":data.side()==1?"Expert":"GTO")+"  /  "+data.title(),x+13,y+24,w-192,BLUE);
        g.fill(x+12,y+38,right,y+40,0xff26466b);
        int progress=flight>0?Math.max(0,tier.ticks()-flight):tier.ticks();
        g.fill(x+12,y+38,x+12+(w-24)*progress/tier.ticks(),y+40,accent);
        if (modules) drawModules(g);
        else if (reviewing) drawReview(g);
        else if (cancelling) {
            int mid=y+h/2;
            text(g,"Отменить оставшиеся рейсы?",x+18,mid-28,w-36,GOLD);
            text(g,"Новых списаний не будет.",x+18,mid-5,w-36,TEXT);
            text(g,"Уже отправленный груз зачтётся после проверки.",x+18,mid+14,w-36,MUTED);
        } else if (returning) {
            int mid=y+h/2;
            var entry=ClientHubReactorCatalog.entry(data.refund());
            text(g,"Вернуть в подключённую МЭ-сеть",x+18,mid-38,w-36,GOLD);
            card(g,x+12,mid-21,w-24,44,true,false);
            ClientHubReactorCatalog.draw(g,data.refund(),entry.stack(),x+20,mid-8);
            text(g,entry.name(),x+46,mid-11,w-64,TEXT);
            text(g,notice(),x+46,mid+4,w-64,BLUE);
        } else if (data.running()) drawSeries(g,right,base);
        else {
            int col=Math.min(105,(w-32)/3);
            text(g,"Груз   "+freight.size()+" / "+tier.slots()+"    ·    "+tier.ticks()/20+" с",x+15,y+48,w-31-2*col,TEXT);
            text(g,"В МЭ-сети",right-2*col,y+48,col,BLUE);
            text(g,!entries.isEmpty() && selected().quota()!=null?"На сегодня":"Осталось",right-col,y+48,col,GOLD);
            if (entries.isEmpty()) text(g,"Нет доступных отправок.",x+18,y+69,w-36,MUTED);
            else if (data.canSend()) weightBar(g,tier,draftMass());
            int margin=entries.size()>rows?107:12;
            if (margin==107) text(g,(first/rows+1)+" / "+((entries.size()+rows-1)/rows),x+38,base-20,40,TEXT);
            boolean locked=!entries.isEmpty() && selected().locked(tier);
            int space=w-margin-(data.owner()&&tier.automatic()&&data.canSend()&&!locked?88:12);
            String note=notice();
            text(g,note,x+margin,base-20,space,data.canSend()&&!locked?BLUE:GOLD);
            if (mx>=x+margin && mx<x+margin+space && my>=base-24 && my<base-8 && bodyWidth(font,note)>space)
                g.renderTooltip(font,Component.literal(note),mx,my);
            if (!data.refund().isEmpty()) text(g,ClientHubReactorCatalog.entry(data.refund()).name(),x+12,base+6,w-159,TEXT);
            else if (!data.canSend()) text(g,"Модули  ·  "+tier.label()+"   /   "+num(tier.items())+" шт.   /   "+num(tier.fluid())+" мБ",x+12,base+6,w-24,MUTED);
        }
        super.render(g,mx,my,delta);
    }

    private void drawName(GuiGraphics g,String name,int left,int top,int space,int minTier,int color) {
        boolean locked=!data.tier().supports(minTier);
        text(g,name,left,top+(minTier>=0?2:8),space,locked?MUTED:color);
        if (minTier>=0) {
            var required=ZenithTier.at(minTier);
            text(g,(locked?"Нужен ":"")+"Зенит "+required.label(),left,top+13,space,locked?GOLD:BLUE);
        }
    }

    private final class Line extends AbstractButton {
        final int i;
        Line(int i) {
            super(ProjectReceiverScreen.this.x+12,ProjectReceiverScreen.this.y+61+(i-first)*26,w-24,24,
                    Component.literal(entries.get(i).name()));
            this.i=i;
            var r=data.rows().get(i);
            String access=r.locked(data.tier()) ? ZenithTier.upgradeHint(r.minTier())
                    : "За рейс до "+num(data.tier().loadLimit(r.id(),r.weight(),massExcept(i)))+r.unit()+" по весу и объёму";
            setTooltip(Tooltip.create(Component.literal((r.cargo()?"Экспедиция":data.title())+" · "+getMessage().getString()
                    +"\n"+HubReactorMaterial.registryId(r.id())+"\nВ МЭ-сети  "+num(r.stock())+r.unit()
                    +"\nВес  "+num(r.weight())+(HubReactorMaterial.liquid(r.id())?" за 1 000 мБ":" за 1 шт.")
                    +"\n"+access
                    +(r.quota()==null?"":"\n"+r.quota().hint()))));
        }
        @Override public void onPress() {
            if (timeout==0 && index!=i) {select(i);}
        }
        @Override protected void renderWidget(GuiGraphics g,int mx,int my,float dt) {
            int l=getX(),top=getY(),right=l+getWidth(),col=Math.min(105,(w-32)/3);
            var row=data.rows().get(i);
            var e=entries.get(i);
            card(g,l,top,getWidth(),24,i==index,isHoveredOrFocused());
            ClientHubReactorCatalog.draw(g,e.id(),e.stack(),l+5,top+4);
            if (freight.containsKey(i)) g.fill(l+1,top+3,l+4,top+21,GREEN);
            boolean locked=row.locked(data.tier());
            drawName(g,(freight.containsKey(i)?"✓ ":"")+(row.cargo()?"↗ ":"")+e.name(),
                    l+26,top,getWidth()-2*col-30,row.minTier(),i==index?TEXT:MUTED);
            text(g,num(row.stock()),right-2*col,top+8,col-6,locked?MUTED:BLUE);
            boolean daily=row.quota()!=null && row.quota().left()==0;
            text(g,daily?"До 00:00":row.left()==0?"Собрано":num(row.left())+(HubReactorMaterial.liquid(row.id())?" мБ":""),right-col,top+8,col-4,row.left()==0?GREEN:GOLD);
        }
        @Override protected void updateWidgetNarration(NarrationElementOutput out) { defaultButtonNarrationText(out); }
    }
}
