package Crazer.cubeofinterest.cointcoregto;

import net.luckperms.api.LuckPermsProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

import static Crazer.cubeofinterest.cointcoregto.HubReactorAdminNetwork.*;

public final class HubReactorAdmin {
    static final String PERMISSION="cointcoregto.project.admin";
    private enum Action { START, PAUSE, RESUME, ADVANCE, RESET_DEMO }
    private record Menu(UUID stage,boolean demo,List<Action> actions,Options display) {}
    private static final class Session {
        Menu menu;
        boolean visible, busy;
        HubReactorRules opened;
        boolean demo;
        long revision;
        long next;
    }
    private final Map<ServerPlayer,Session> sessions=new HashMap<>();

    public static boolean allowed(ServerPlayer player) {
        return allowed(player,PERMISSION);
    }

    static boolean allowed(ServerPlayer player,String permission) {
        if (player.hasPermissions(3)) return true;
        try {
            var adapter=LuckPermsProvider.get().getPlayerAdapter(ServerPlayer.class);
            return adapter.getUser(player).getCachedData().getPermissionData(adapter.getQueryOptions(player))
                    .checkPermission(permission).asBoolean();
        } catch (RuntimeException | LinkageError unavailable) {
            // The lite hub has no LP. Do not fall back to an OP 2 check here.
            return false;
        }
    }

    private static boolean present(ServerPlayer player) {
        return player.connection!=null && player.connection.connection.isConnected()
                && player.server.getPlayerList().getPlayer(player.getUUID())==player;
    }

    void tick(HubReactor service) {
        if (service.clock()%40!=0) return;
        sessions.keySet().removeIf(p->!present(p));
        for (var player:service.server.getPlayerList().getPlayers()) {
            if (present(player) && supported(player.connection.connection))
                refresh(player,sessions.computeIfAbsent(player,k->new Session()));
        }
    }

    private boolean refresh(ServerPlayer player,Session session) {
        boolean ok=allowed(player);
        if (session.visible!=ok) {
            session.visible=ok;
            if (!ok) session.menu=null;
            send(player,Reply.message(ok?Kind.ALLOW:Kind.DENY,""));
        }
        return ok;
    }

    int open(HubReactor service, ServerPlayer player) {
        if (!allowed(player)) return 0;
        if (!supported(player.connection.connection)) {
            player.sendSystemMessage(Component.literal("Обновите CointCoreGTO для редактора проектов."));
            return 0;
        }
        var plan=service.progress();
        handle(service,player,new Request(plan!=null && plan.site.demo(),0,null));
        return 1;
    }

    private static Menu menu(HubReactor service,ServerPlayer player,boolean demo) {
        if (!HubReactorCommands.admin(player.createCommandSourceStack()) || !service.fresh()) return null;
        var p=service.progress();
        var actions=new ArrayList<Action>();
        var labels=new ArrayList<String>();
        String status=p==null ? "Сбор ещё не запущен" : (p.site.demo()?"Демо":"Сезон")+"  /  "+p.project.title+
                "  ·  "+p.overall()/100+"%"+(p.site.paused()?"  ·  Пауза":"");
        if (p!=null && p.waitingForSite()) status+="  ·  Ждём сборку";
        if (p==null || !demo && p.site.demo() && p.site.paused() && !p.showScheduled()
                && !(p.waitingForSite() && service.installation!=null && service.installation.boundTo(p.run))) {
            actions.add(Action.START);
            labels.add(demo?"Запустить демо":"Запустить сезон");
        } else if (p.site.demo()==demo && p.site.gui()) {
            actions.add(p.site.paused()?Action.RESUME:Action.PAUSE);
            labels.add(p.site.paused()?"Возобновить сбор":"Приостановить сбор");
            if (!HubReactorChain.reactorOnly() && p.canAdvance(p.project.next())) {
                actions.add(Action.ADVANCE);
                labels.add("Начать этап «"+p.project.next().title+"»");
            }
            if (p.canResetDemo()) {
                var blocker=service.demoResetBlocker();
                if (blocker.isEmpty()) {
                    actions.add(Action.RESET_DEMO);
                    labels.add("Сбросить демо · все этапы с нуля");
                } else status=blocker;
            }
        }
        return new Menu(p==null?null:p.site.id(),demo,actions,new Options(UUID.randomUUID(),status,labels));
    }

    void control(HubReactor service,ServerPlayer player,Control request) {
        var session=sessions.get(player);
        if (!present(player) || session==null || session.busy || session.menu==null
                || !session.menu.display.token().equals(request.token()) || !refresh(player,session)) return;
        var old=session.menu;
        session.menu=null;
        var current=menu(service,player,old.demo);
        if (current==null || !Objects.equals(old.stage,current.stage) || !old.actions.equals(current.actions)
                || request.index()<0 || request.index()>=current.actions.size()) {
            send(player,Reply.message(Kind.ERROR,"Состояние изменилось. Обновите данные."));
            return;
        }
        session.busy=true;
        Consumer<String> finish=text->{
            session.busy=false;
            if (present(player)) {
                player.sendSystemMessage(Component.literal(text));
                session.next=0;
                handle(service,player,new Request(old.demo,0,null));
            }
        };
        switch (current.actions.get(request.index())) {
            case START -> service.startGui(current.demo,finish);
            case PAUSE -> service.pause(true,finish);
            case RESUME -> service.pause(false,finish);
            case ADVANCE -> service.advance(service.progress().project.next(),finish);
            case RESET_DEMO -> service.resetDemo(player.getUUID(),finish);
        }
    }

    void handle(HubReactor service,ServerPlayer player,Request req) {
        if (!present(player) || !supported(player.connection.connection)) return;
        var session=sessions.computeIfAbsent(player,k->new Session());
        if (session.busy) return;
        if (service.clock()<session.next) {
            if (session.visible) send(player,Reply.message(Kind.ERROR,"Подождите секунду и повторите."));
            return;
        }
        session.next=service.clock()+3;
        if (!refresh(player,session)) return;
        if (req.draft()!=null) {
            if (session.opened==null || session.demo!=req.demo() || session.revision!=req.revision()) {
                send(player,Reply.message(Kind.ERROR,"Сначала обновите данные редактора"));
                return;
            }
            String error=HubReactorEscrow.validate(session.opened,req.draft(),service.settings.lobby());
            if (!error.isEmpty()) {
                send(player,Reply.message(Kind.ERROR,error));
                return;
            }
        }
        session.busy=true;
        UUID actor=player.getUUID();
        service.async(()->service.store.rules.edit(req.demo(),req.revision(),req.draft(),actor),result->{
            session.busy=false;
            if (!present(player) || !refresh(player,session)) return;
            if (!result.error().isEmpty()) {
                send(player,Reply.message(Kind.ERROR,result.error()));
                return;
            }
            var v=result.current();
            session.opened=v.rules();
            session.demo=req.demo();
            session.revision=v.revision();
            if (req.draft()!=null) service.refreshRules();
            session.menu=menu(service,player,req.demo());
            send(player,new Reply(req.draft()==null?Kind.OPEN:Kind.SAVED,req.demo(),v.revision(),result.completed(),v.rules(),"",
                    session.menu==null?null:session.menu.display));
        },()->{
            session.busy=false;
            if (present(player) && refresh(player,session))
                send(player,Reply.message(Kind.ERROR,"Нет подтверждения от базы. Обновите данные."));
        });
    }
}
