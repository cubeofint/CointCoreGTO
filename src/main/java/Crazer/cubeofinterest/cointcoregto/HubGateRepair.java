package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.common.util.FakePlayer;
import java.util.*;
import static Crazer.cubeofinterest.cointcoregto.HubGateStore.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorPlan.Delivery;

/** The engineer's contract UI validates proximity and era on the game server before calling request. */
public final class HubGateRepair {
    private final HubReactor r;
    private UUID run;
    private Board board=Board.EMPTY;
    private boolean failed;
    private final Map<UUID,Long> requests=new HashMap<>();
    private final Map<UUID,Integer> synced=new HashMap<>();
    HubGateRepair(HubReactor r) { this.r=r; }

    void update(UUID id,Board next) {
        if (!Objects.equals(run,id)) {
            synced.clear();requests.clear();run=id;board=Board.EMPTY;
        } else if (id!=null && !board.ready() && next.ready()) {
            r.server.getPlayerList().broadcastSystemMessage(Component.literal(
                    "Диспетчер · Ремонт завершён. Оба контура восстановили «Параллакс». Расписание в /resonance"),false);
        }
        board=next;
        if (id==null || r.settings.lobby()) return;
        requests.values().removeIf(t->t<r.clock());
        for(var player:r.server.getPlayerList().getPlayers()) {
            var uuid=player.getUUID();
            int amount=next.credits().getOrDefault(new Account(r.settings.node(),uuid),0);
            if(amount<=synced.getOrDefault(uuid,0))continue;
            try {
                var api=Class.forName("com.coint.economy.api.GluonApi");
                int add=(int)api.getMethod("creditGateTotal",UUID.class,UUID.class,int.class).invoke(null,uuid,id,amount);
                if (add<0)continue; // Wallet unavailable or full. Retry after the next heartbeat.
                synced.put(uuid,amount);
                if(add>0)player.sendSystemMessage(Component.literal("Игорь Соколов · Ремонт врат · Глюоны +"+add));
            } catch(ReflectiveOperationException | LinkageError e) {
                if(!failed)org.apache.logging.log4j.LogManager.getLogger("CointCoreGTO:Gate").error("Gate wallet unavailable",e);
                failed=true;
                return;
            }
        }
    }

    boolean repaired(HubReactorPlan p) { return p.site.demo() || p.run.equals(run) && board.ready(); }
    Board board() { return board; }
    String status() {
        if (r.progress()==null || !r.progress().run.equals(run) || !r.fresh())return "Нет актуальных данных ремонта.";
        if (r.progress().site.demo())return "Демо · Ремонт не требуется.";
        return "Параллакс · "+(board.ready()?"Восстановлен":"Ремонт")+" · "+board.total()+" / "+GOAL+
                "\nИнженеры · "+String.join("   ",board.players())+"\nКоманды · "+String.join("   ",board.teams())+
                (board.ready()?"":"\nИгорь Соколов на спавне своего контура · Ремонт врат · от HV");
    }

    // Public entry point shared with the separately built UI. No player-provided score, UUID or tier.
    public static Map<String,String> request(ServerPlayer p,String era,String receiptRun,String item,int amount) {
        var service=HubReactor.get(p.server);
        if(service==null || service.settings.lobby() || p instanceof FakePlayer || !p.server.isSameThread())
            return Map.of("notice","Приёмка на этом сервере недоступна.");
        return service.gate.visit(p,era.toLowerCase(Locale.ROOT),receiptRun,item,amount);
    }

    private Map<String,String> visit(ServerPlayer player,String era,String expected,String item,int amount) {
        var plan=r.progress();
        if(plan==null || !plan.phased() || !plan.run.equals(run) || !r.fresh())return Map.of("notice","Ожидаем данные станции.");
        if(plan.site.demo())return Map.of("notice","В демо ремонт не требуется.");
        var uuid=player.getUUID();
        var out=new LinkedHashMap<String,String>();
        out.put("run",run.toString());
        out.put("total",""+board.total());
        out.put("goal",""+GOAL);
        out.put("top",String.join("\n",board.players()));
        out.put("teams",String.join("\n",board.teams()));
        out.put("credit",""+board.credits().getOrDefault(new Account(r.settings.node(),uuid),0));
        int rate=multiplier(era);
        out.put("rate",""+rate);
        String notice=board.ready()?"Ремонт завершён. Окна перехода в /resonance.":rate==0?"Сдача откроется в эпоху HV.":r.blocked(player);
        if(plan.complete())notice="Сезон завершён.";
        if(!notice.isEmpty()){out.put("notice",notice);return out;}
        var inventory=new HashMap<String,Integer>();
        String prefix=itemPrefix(era);
        for(var stack:player.getInventory().items) {
            var key=HubReactorEscrow.item(stack);
            if(key.startsWith(prefix) && value(key)==rate)
                inventory.merge(key,stack.getCount(),Integer::sum);
        }
        for(var suffix:PARTS) {
            String id=prefix+suffix;
            var key=net.minecraft.resources.ResourceLocation.tryParse(id);
            if(!net.minecraftforge.registries.ForgeRegistries.ITEMS.containsKey(key))continue;
            int number=count(board.total(),Math.min(64,inventory.getOrDefault(id,0)),rate);
            out.put(id,""+number);
        }
        if(item.isEmpty())return out;
        if (!run.toString().equals(expected) || amount<=0 || amount>64 || !item.startsWith(prefix)
                || amount>Integer.parseInt(out.getOrDefault(item,"0")) || requests.getOrDefault(uuid,0L)>r.clock())
            return Map.of("notice","Состав, эпоха или остаток изменились. Обновите список.");
        requests.put(uuid,r.clock()+20);
        try {
            var author=HubReactorTeams.capture(player);
            String owner=HubReactorTeams.leader(player,author);
            var delivery=new Delivery(UUID.randomUUID(),run,uuid,r.settings.node(),item,amount,author,PREFIX+owner,"");
            HubReactorEscrow.take(player,delivery,true);
            r.submit(player);
            out.keySet().removeIf(k->k.startsWith(prefix));
            out.put("notice","Отправлено на проверку. Обновите через несколько секунд.");
        } catch(RuntimeException | LinkageError e) {
            org.apache.logging.log4j.LogManager.getLogger("CointCoreGTO:Gate").warn("Gate receipt failed for {}",uuid,e);
            return Map.of("notice","Проверьте инвентарь и дождитесь обработки поставки.");
        }
        return out;
    }
}
