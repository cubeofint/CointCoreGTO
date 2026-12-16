package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorArchitectNetwork.*;

/** The hub owns each selection and issues a single-use permit for the checked empty site. */
public final class HubReactorArchitect {
    private static final String MARK="CointProjectArchitect";
    final HubReactorLibrary library;
    private final HubReactor service;
    private final Map<ServerPlayer,Session> sessions=new HashMap<>();
    private boolean effectsVisible;
    private final HubReactorMotionNetwork.Server animations=new HubReactorMotionNetwork.Server();

    record Permit(UUID token,UUID id,UUID run,BlockPos center,int turns,long until) {
        boolean matches(Request r,UUID season,long tick) {
            return r.action()==Action.BIND && tick<=until && token.equals(r.token()) && id.equals(r.id())
                    && run.equals(season) && center.equals(r.center()) && turns==r.turns();
        }
    }

    private static final class Session {
        BlockPos first,second,target;
        UUID capture;
        Permit permit;
        long expires,nextScan,nextSave;
        boolean complete() { return first!=null && second!=null; }
        void reset() { first=second=target=null;capture=null;permit=null; }
    }

    HubReactorArchitect(HubReactor service) {
        this.service=service;
        library=HubReactorLibrary.open(service.server.overworld());
    }

    public static boolean tool(ItemStack s) {
        return s.is(Items.BLAZE_ROD) && s.hasTag() && s.getTag().getBoolean(MARK);
    }
    private static ItemStack wand() {
        var stack=new ItemStack(Items.BLAZE_ROD);
        stack.getOrCreateTag().putBoolean(MARK,true);
        stack.setHoverName(Component.literal("Архитектор · Мировые проекты").withStyle(ChatFormatting.AQUA));
        var lines=new net.minecraft.nbt.ListTag();
        for(String text:new String[]{"ЛКМ и ПКМ — два угла чертежа","Shift + ПКМ — площадка над блоком","ПКМ в воздух — библиотека"})
            lines.add(net.minecraft.nbt.StringTag.valueOf(Component.Serializer.toJson(Component.literal(text).withStyle(ChatFormatting.GRAY))));
        stack.getOrCreateTagElement("display").put("Lore",lines);
        return stack;
    }

    private static void give(ServerPlayer p,Session s) {
        var inv=p.getInventory();
        if (inv.items.stream().noneMatch(HubReactorArchitect::tool) && !tool(p.getOffhandItem())) {
            int empty=inv.getFreeSlot();
            if (empty<0) throw new IllegalArgumentException("Освободи ячейку инвентаря для инструмента.");
            inv.setItem(empty,wand());
            inv.setChanged();
            p.containerMenu.broadcastChanges();
        }
        send(p,new Selection(s.first,s.second,true));
        p.sendSystemMessage(Component.literal("Архитектор · Возьми стержень в основную руку. ЛКМ и ПКМ — углы, Shift + ПКМ — место стройки. ПКМ в воздух — библиотека.").withStyle(ChatFormatting.AQUA));
    }

    void tick(boolean changing) {
        library.tick(service,changing);
        animations.tick(service,library);
        if (service.clock()%40==0) syncEffects();
        if (service.clock()%100==0) sessions.entrySet().removeIf(e->e.getKey().hasDisconnected() || e.getValue().expires<service.clock());
    }

    void motion(ServerPlayer player,HubReactorMotionNetwork.Request req) {
        animations.receive(service,library,player,req);
    }

    private void syncEffects() {
        var sites=library.scenes(service.progress());
        if (sites.isEmpty() && !effectsVisible) return;
        effectsVisible=!sites.isEmpty();
        for (var player:service.server.overworld().players()) {
            if (!HubReactorEffectNetwork.supported(player.connection.connection)) continue;
            var nearby=sites.stream().filter(site->player.blockPosition().distSqr(site.center())<224*224).toList();
            HubReactorEffectNetwork.send(player,new HubReactorEffectNetwork.Snapshot(nearby));
        }
    }

    void editEffects(ServerPlayer player,HubReactorEffectNetwork.Edit request) {
        var id=request.id();
        try {
            var e=library.find(id);
            if (e==null || library.unavailable()) throw new IllegalArgumentException("Чертёж недоступен. Обнови библиотеку.");
            var m=e.mount;
            if (m!=null && m.removing) throw new IllegalArgumentException("Дождись завершения разборки.");
            boolean save=request.draft()!=null;
            if (save) {
                var session=sessions.computeIfAbsent(player,k->new Session());
                if (session.nextSave>service.clock()) throw new IllegalArgumentException("Подожди секунду перед сохранением.");
                session.nextSave=service.clock()+10;
                session.expires=service.clock()+20*60*30;
                library.updateEffects(e,request.draft());
            }
            var site=new HubReactorEffectNetwork.Site(id,e.template.layout(),m==null?BlockPos.ZERO:m.center,
                    m==null?0:m.turns,e.effects.layers());
            HubReactorEffectNetwork.send(player,new HubReactorEffectNetwork.Reply(id,save?"Эффекты сохранены.":"",
                    site,m!=null,e.effects.revision(),e.template.preview()));
        } catch (IllegalArgumentException ex) {
            HubReactorEffectNetwork.send(player,HubReactorEffectNetwork.Reply.error(id,ex.getMessage()));
        }
    }

    static int open(ServerPlayer player,boolean tool) {
        var svc=HubReactor.get(player.server);
        if (svc==null || svc.architect==null || !HubReactorCommands.admin(player.createCommandSourceStack())) return 0;
        if (!supported(player.connection.connection)) {
            player.sendSystemMessage(Component.literal("Для чертежей нужен обновлённый клиент GTO."));
            return 0;
        }
        svc.architect.handle(player,Request.simple(tool?Action.TOOL:Action.OPEN,BlockPos.ZERO));
        return 1;
    }

    private void panel(ServerPlayer p,Session s,UUID selected,String text,boolean capture) {
        UUID token=capture?s.capture:s.permit==null?null:s.permit.token;
        send(p,new Panel(s.first,s.second,s.target,library.cards(),selected,token,text,capture));
    }

    private void mark(ServerPlayer player,Session s,Request req) {
        var pos=req.center();
        var level=service.server.overworld();
        if (!tool(player.getMainHandItem()) || !level.isInWorldBounds(pos)
                || player.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos))>64
                || level.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4)==null
                || level.isEmptyBlock(pos)) {
            player.displayClientMessage(Component.literal("Возьми стержень и выбери блок в пределах досягаемости."),true);
            return;
        }
        if (req.action()==Action.TARGET) {
            s.target=pos.above();
            panel(player,s,null,"Центр нижнего слоя · "+s.target.toShortString(),false);
            return;
        }
        if (req.action()==Action.FIRST) {
            s.first=pos;
            s.second=null;
            s.capture=null;
        } else {
            if (s.first==null) {
                player.displayClientMessage(Component.literal("Сначала выбери первый угол левой кнопкой мыши."),true);
                return;
            }
            s.second=pos;
            s.capture=UUID.randomUUID();
        }
        send(player,new Selection(s.first,s.second,false));
        if (s.complete()) panel(player,s,null,"",true);
        else player.displayClientMessage(Component.literal("Первый угол · "+pos.toShortString()+"   ПКМ — второй угол").withStyle(ChatFormatting.AQUA),true);
    }

    void handle(ServerPlayer player,Request req) {
        var s=sessions.computeIfAbsent(player,k->new Session());
        long tick=service.clock();
        s.expires=tick+20*60*30;
        Permit proof=s.permit;
        s.permit=null;
        boolean capture=false;
        try {
            if (library.unavailable()) throw new IllegalArgumentException("Ошибка чтения библиотеки. Проверь журнал хаба.");
            if (req.action()==Action.SAVE || req.action()==Action.CHECK || req.action()==Action.BIND) {
                capture=req.action()==Action.SAVE && s.complete();
                if (tick<s.nextScan && req.action()!=Action.BIND) throw new IllegalArgumentException("Подожди секунду перед повторной проверкой.");
                s.nextScan=tick+8;
            }
            var level=service.server.overworld();
            switch (req.action()) {
                case FIRST, SECOND, TARGET -> { mark(player,s,req);return; }
                case TOOL -> { give(player,s);return; }
                case CLEAR -> {
                    s.reset();
                    send(player,new Selection(null,null,false));
                    panel(player,s,null,"Выделение снято.",false);
                    return;
                }
                case EDIT, OPEN -> {
                    boolean edit=req.action()==Action.EDIT;
                    if (edit && !s.complete()) throw new IllegalArgumentException("Сначала выдели два угла стержнем.");
                    panel(player,s,null,"",edit);
                    return;
                }
                case SAVE -> {
                    if (!s.complete() || s.capture==null || !s.capture.equals(req.token()))
                        throw new IllegalArgumentException("Выделение изменилось. Проверь оба угла.");
                    var name=library.checkName(req.name());
                    var template=HubReactorTemplate.capture(level,s.first,s.second);
                    var entry=library.add(name,req.project(),template);
                    s.reset();
                    send(player,new Selection(null,null,false));
                    panel(player,s,entry.id,"Сохранено · "+name+" · "+template.size()+" блоков. Оригинал цел.",false);
                    return;
                }
            }
            var e=library.find(req.id());
            if (e==null) throw new IllegalArgumentException("Чертёж не найден. Обнови библиотеку.");
            switch(req.action()) {
                case CHECK,BIND -> {
                    if (e.mount!=null) throw new IllegalArgumentException("Этот чертёж уже установлен.");
                    var current=service.progress();
                    if (current==null || !current.site.gui() || !service.readyToMount())
                        throw new IllegalArgumentException("Сначала запусти сезон через GUI и дождись ответа базы.");
                    if (req.action()==Action.BIND && (proof==null || !proof.matches(req,current.run,tick)))
                        throw new IllegalArgumentException("Повтори проверку места. Подтверждение устарело.");
                    var m=new HubReactorMount(e.template,current.run,req.center(),req.turns());
                    if (service.installation.overlaps(m.box) || library.overlaps(m.box) || service.resonance.world.overlaps(m.box))
                        throw new IllegalArgumentException("Это место зарезервировано под другую постройку.");
                    String problem=m.inspect(level);
                    if (!problem.isEmpty()) throw new IllegalArgumentException(problem);
                    if (req.action()==Action.CHECK) {
                        s.permit=new Permit(UUID.randomUUID(),e.id,current.run,m.center,m.turns,tick+2400);
                        panel(player,s,e.id,"Место свободно. Подтверди монтаж в течение 2 минут.",false);
                        return;
                    }
                    library.bind(e,m);
                    s.target=null;
                    panel(player,s,e.id,"Площадка закреплена · "+e.project.title,false);
                }
                case PAUSE,RESUME,REMOVE -> {
                    library.manage(e,req.action());
                    panel(player,s,e.id,req.action()==Action.REMOVE ? "Начата разборка. Чертёж сохранится." : e.mount.status(),false);
                }
                case DELETE -> {
                    library.delete(e);
                    panel(player,s,null,"Чертёж удалён из библиотеки.",false);
                }
                default -> throw new IllegalArgumentException("Проверь действие.");
            }
        } catch (IllegalArgumentException ex) {
            String message=ex.getMessage();
            panel(player,s,req.id(),message==null || message.length()>300?"Не удалось обработать чертёж.":message,capture);
        }
    }
}
