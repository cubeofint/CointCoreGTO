package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraftforge.event.entity.living.LivingExperienceDropEvent;
import net.minecraftforge.event.entity.living.LivingHealEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.UUID;
import java.util.function.Consumer;

import static Crazer.cubeofinterest.cointcoregto.HubReactorExpedition.*;

@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID)
public final class HubReactorExpeditionService {
    private static final UUID SPEED = UUID.fromString("bbfe90cc-75f0-47c4-a701-7644935adb4d");
    private HubReactorRules activeRules=HubReactorRules.defaults(false);
    private final HubReactor owner;
    private final HubReactorExpeditionStore store;
    private Snapshot snapshot;
    private boolean reading;
    private long nextRead, lastRead=-1000;
    private Route active;
    private UUID announced;
    private Phase lastPhase;

    HubReactorExpeditionService(HubReactor owner, HubReactorExpeditionStore store) {
        this.owner=owner;
        this.store=store;
    }

    private boolean current() {
        if (!enabled()) return false;
        var p=owner.progress();
        return snapshot!=null && p!=null && snapshot.run().equals(p.run) && owner.fresh()
                && owner.clock()-lastRead<=300;
    }

    Panel panel(UUID who) { return current() ? snapshot.panel(who) : null; }

    int limit(ServerPlayer player, UUID mission, HubReactorMaterial mat, int side, int stock) {
        return Math.min(64,limitBulk(player,mission,mat,side,stock));
    }

    int limitBulk(ServerPlayer player, UUID mission, HubReactorMaterial mat, int side, int stock) {
        if (!enabled()) return 0;
        var panel=panel(player.getUUID());
        if (panel==null || !mission.equals(panel.mission()) || panel.phase()!=Phase.LOAD) return 0;
        return panel.bulkLimit(owner.progress().site.demo(),side,panel.rules().bill(panel.route()).indexOf(mat),stock);
    }

    void refresh() { nextRead=0; }

    void reset() {
        snapshot=null;
        announced=null;
        refresh();
        activate(null);
    }

    void tick() {
        if (!enabled()) return;
        var plan=owner.progress();
        long tick=owner.clock();
        if (!reading && tick>=nextRead && owner.fresh() && plan!=null && plan.gateBuilt()) {
            reading=true;
            owner.async(()->store.sync(plan,owner.settings.lobby(),null),result->{
                reading=false;
                accept(result.state());
            },()->{
                reading=false;
                snapshot=null;
                nextRead=owner.clock()+100;
            });
        }
        Route next=null;
        if (!owner.settings.lobby() && current() && snapshot.summary().phase()==Phase.REWARD && snapshot.left()>0)
            next=snapshot.summary().route();
        activate(next);
    }

    private void activate(Route next) {
        var config=next==null || snapshot==null ? HubReactorRules.defaults(false) : snapshot.summary().rules();
        if (next==active && activeRules.equals(config)) return;
        activeRules=config;
        var old=active;
        active=next;
        if (old==Route.BOREAS || next==Route.BOREAS)
            for (var player:owner.server.getPlayerList().getPlayers()) speed(player);
    }

    void vote(ServerPlayer player, UUID mission, Route route, Consumer<Boolean> complete) {
        if (!current() || !snapshot.summary().mission().equals(mission)
                || snapshot.summary().phase()!=Phase.VOTE || snapshot.left()<=0) {
            complete.accept(false);
            return;
        }
        var vote=new HubReactorExpeditionStore.Vote(mission,player.getUUID(),route);
        var plan=owner.progress();
        owner.async(()->store.sync(plan,owner.settings.lobby(),vote),result->{
            accept(result.state());
            complete.accept(result.voted());
        },()->complete.accept(false));
    }

    private void accept(Snapshot next) {
        if (!enabled()) return;
        if (next==null || owner.progress()==null || !next.run().equals(owner.progress().run)) {
            snapshot=null;
            nextRead=owner.clock()+30;
            return;
        }
        snapshot=next;
        lastRead=owner.clock();
        Panel p=next.summary();
        int left=next.left();
        nextRead=lastRead+(p.phase()==Phase.LOAD ? 60 : Math.max(1,Math.min((left+49)/50,p.phase()==Phase.VOTE?60:160)));
        if (p.mission().equals(announced) && p.phase()==lastPhase) return;
        boolean initial=announced==null;
        announced=p.mission();
        lastPhase=p.phase();
        if (initial && p.phase()!=Phase.VOTE || left==0 && p.phase()!=Phase.LOAD) return;
        String note=switch(p.phase()) {
            case VOTE -> "Выберите маршрут для Normal и Expert. Осталось " + HubReactorGrid.timer(left);
            case LOAD -> "Курс на " + p.route().title + "! Соберите груз на обоих серверах.";
            case OUTBOUND -> "Корабль вылетел к цели «" + p.route().title + "».";
            case RETURN -> "Цель «" + p.route().title + "» достигнута. Корабль возвращается.";
            case REWARD -> "Корабль вернулся! " + p.rules().effect(p.route()) + " на обоих серверах · " + HubReactorGrid.timer(left);
        };
        var link=Component.literal("  [Экспедиции]").withStyle(s->s.withColor(ChatFormatting.GOLD)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND,"/project expedition")));
        owner.server.getPlayerList().broadcastSystemMessage(Component.literal("Экспедиция · "+note)
                .withStyle(ChatFormatting.AQUA).append(link),false);
    }

    String status() {
        if (owner.progress()==null || !owner.progress().gateBuilt()) return "Экспедиции откроются после постройки врат.";
        if (!current()) return "Экспедиции · Ожидаем данные хаба.";
        var p=snapshot.summary();
        String route=p.route()==null ? "" : " · "+p.route().title+" · "+p.rules().effect(p.route());
        String state=p.phase()==Phase.LOAD ? "Осталось предметов "+p.missing(owner.progress().site.demo())
                : HubReactorGrid.timer(snapshot.left());
        return "Экспедиция №"+(p.round()+1)+" · "+p.phase().title+route+" · "+state;
    }

    private static Route bonus(ServerPlayer player) {
        if (!enabled()) return null;
        var service=HubReactor.get(player.server);
        return service==null ? null : service.expeditions.active;
    }

    private static int percent(ServerPlayer player, Route route) {
        return HubReactor.get(player.server).expeditions.activeRules.percent(route);
    }

    private static void speed(ServerPlayer player) {
        var attr=player.getAttribute(Attributes.MOVEMENT_SPEED);
        if (attr==null) return;
        if (attr.getModifier(SPEED)!=null) attr.removeModifier(SPEED);
        if (bonus(player)==Route.BOREAS)
            attr.addTransientModifier(new AttributeModifier(SPEED,"Coint expedition",percent(player,Route.BOREAS)/100d,
                    AttributeModifier.Operation.MULTIPLY_TOTAL));
    }

    @SubscribeEvent public static void join(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) speed(player);
    }
    @SubscribeEvent public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) speed(player);
    }
    @SubscribeEvent public static void experience(LivingExperienceDropEvent event) {
        net.minecraft.world.entity.player.Player attacker=event.getAttackingPlayer();
        if (attacker instanceof ServerPlayer player && event.getEntity() instanceof Mob && bonus(player)==Route.HELIOS) {
            int amount=event.getDroppedExperience();
            if (amount>0) event.setDroppedExperience(boostedExperience(amount,
                    percent(player,Route.HELIOS),event.getEntity().getRandom().nextInt(100)));
        }
    }
    @SubscribeEvent public static void heal(LivingHealEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getAmount()>0 && bonus(player)==Route.EDEN)
            event.setAmount(event.getAmount()*(1+percent(player,Route.EDEN)/100f));
    }
}
