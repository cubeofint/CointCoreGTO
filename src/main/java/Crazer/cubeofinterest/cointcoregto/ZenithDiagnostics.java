package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.ProjectReceiver.Device;
import Crazer.cubeofinterest.cointcoregto.industry.ZenithMachine;
import appeng.api.networking.IGrid;
import appeng.api.networking.IManagedGridNode;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;

import java.util.*;
import java.util.function.Predicate;

import static Crazer.cubeofinterest.cointcoregto.HubReactorZenith.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorZenith.Status.*;

/** Game nodes only. The receiver remains the sole authority for all order and grid operations. */
final class ZenithDiagnostics {
    private ZenithDiagnostics() {}

    // Both endpoints are weak. Even an interrupted integrated server shutdown cannot retain a level.
    private static final Directory<MinecraftServer,Device> LOADED=new Directory<>();

    record Selection<T>(List<T> entries,int total) {}

    static final class Directory<S,T> {
        private final Map<S,Map<UUID,Set<T>>> servers=new WeakHashMap<>();

        void add(S server,UUID owner,T device) {
            if (owner==null) return;
            servers.computeIfAbsent(server,k->new HashMap<>())
                    .computeIfAbsent(owner,k->Collections.newSetFromMap(new WeakHashMap<>())).add(device);
        }

        void remove(S server,UUID owner,T device) {
            var index=servers.get(server);
            if (index==null || owner==null) return;
            var devices=index.get(owner);
            if (devices!=null && devices.remove(device) && devices.isEmpty()) index.remove(owner);
            if (index.isEmpty()) servers.remove(server);
        }

        Selection<T> select(S server,UUID owner,Predicate<T> visible,Comparator<T> priority) {
            var index=servers.get(server);
            var devices=index==null?null:index.get(owner);
            if (devices==null) return new Selection<>(List.of(),0);
            int total=0;
            var selected=new ArrayList<T>(MAX_PORTS);
            for (var device:devices) {
                if (!visible.test(device)) continue;
                total++;
                int i=Collections.binarySearch(selected,device,priority);
                if (i<0) i=-i-1;
                if (i>=MAX_PORTS) continue;
                if (selected.size()==MAX_PORTS) selected.remove(MAX_PORTS-1);
                selected.add(i,device);
            }
            return new Selection<>(List.copyOf(selected),total);
        }
    }

    static void track(ServerLevel world,UUID owner,Device device) {
        LOADED.add(world.getServer(),owner,device);
    }

    static void untrack(ServerLevel world,UUID owner,Device device) {
        LOADED.remove(world.getServer(),owner,device);
    }

    static BlockEntity loadedAt(ServerLevel world,BlockPos pos) {
        var chunk=world.getChunkSource().getChunkNow(pos.getX()>>4,pos.getZ()>>4);
        return chunk==null ? null : chunk.getBlockEntities().get(pos);
    }

    static String dimension(Device device) {
        String key=device.getLevel().dimension().location().toString();
        return key.substring(0,Math.min(key.length(),128));
    }

    static Ports snapshot(ServerPlayer player,HubReactor core) {
        if (player.server!=core.server || !core.server.isSameThread() || core.settings.lobby()) return Ports.EMPTY;
        var priority=Comparator.comparingInt(Device::diagnosticPriority)
                .thenComparing(ZenithDiagnostics::dimension).thenComparing(Device::getBlockPos);
        var selected=LOADED.select(core.server,player.getUUID(),d->d.visibleTo(player),priority);
        if (selected.entries().isEmpty()) return Ports.EMPTY;
        var author=core.contributor(player);
        var result=new ArrayList<Port>(selected.entries().size());
        for (var device:selected.entries()) result.add(device.diagnostic(player,core,author));
        return new Ports(result,selected.total());
    }

    record Advice(Status status,String reason) {
        Advice {
            if (reason.length()>180) reason=reason.substring(0,179)+"…";
        }
    }

    private static ZenithMachine controller(Device device) {
        for (var dir:Direction.Plane.HORIZONTAL) {
            var adjacent=loadedAt((ServerLevel)device.getLevel(),device.getBlockPos().relative(dir));
            if (adjacent!=null && MetaMachine.getMachine(adjacent) instanceof ZenithMachine machine
                    && machine.receiverPos().equals(device.getBlockPos())) return machine;
        }
        return null;
    }

    static Advice inspect(ServerPlayer player,HubReactor core,HubReactorPlan.Author author,Device device,
                          IManagedGridNode node,ZenithSeries series,String lastClosure,boolean waiting,int ticks) {
        var refund=HubReactorEscrow.refund(player);
        boolean pending=HubReactorEscrow.pending(player);
        if (refund!=null) {
            if (pending) return new Advice(WAITING,"Возврат после проверки остальных позиций. Дождись подтверждения.");
            return new Advice(BLOCKED,player.getUUID().equals(refund.owner())
                    ?"Открой приёмник и верни остаток в МЭ-сеть."
                    :"Верни остаток через приёмник прежнего владельца.");
        }
        if (ticks>0 && series==null) return flight(pending);
        var machine=controller(device);
        if (machine==null) return new Advice(BLOCKED,"Проверь сборку «Зенита» и загрузку чанка контроллера.");
        var permit=ZenithLimit.inspect(player,machine,ticks==0);
        if (!permit.allowed()) return new Advice(BLOCKED,permit.reason());
        if (!machine.hasAssembledFrame()) return new Advice(BLOCKED,"Проверь сборку «Зенита».");
        var endpoint=node.getNode();
        if (endpoint==null) return new Advice(BLOCKED,"Нет связи с МЭ-сетью. Проверь кабель приёмника.");
        if (!endpoint.isPowered()) return new Advice(BLOCKED,"Нет питания МЭ-сети. Проверь кабель и источник энергии.");
        if (!endpoint.meetsChannelRequirements()) return new Advice(BLOCKED,"Выдели приёмнику свободный канал МЭ-сети.");
        var grid=node.isOnline()?node.getGrid():null;
        if (grid==null) return new Advice(WAITING,"Подключение к МЭ-сети. Проверь кабель и контроллер.");
        if (series==null) {
            if (lastClosure!=null) return new Advice(IDLE,"Последняя серия завершена. "+lastClosure);
            return new Advice(IDLE,"Открой приёмник, чтобы выбрать груз и запустить рейс.");
        }
        String pause=device.pausedFor(player,grid,machine);
        if (ticks>0 && pause.isEmpty()) return flight(pending);
        if (pending || core.cooling(player.getUUID())) return new Advice(WAITING,"Дождись подтверждения предыдущей поставки.");
        if (!core.fresh()) return new Advice(WAITING,"Обновляем данные проекта. Дождись ответа хаба.");
        var cargo=checkCargo(player,core,author,series,waiting && pause.isEmpty()?grid:null);
        if (cargo!=null) return cargo;
        if (!pause.isEmpty()) return new Advice(PAUSED,pause+" Нажми «Продолжить» у приёмника.");
        if (!HubReactor.canUseInventory(player)) return new Advice(WAITING,"Закрой контейнер и дождись конца перехода.");
        return new Advice(RUNNING,"Следующий рейс запустится автоматически. Оставайся в игре.");
    }

    // Historical or paused orders never inspect grid stock. A mixed order can proceed if any line can.
    static Advice checkCargo(ServerPlayer player,HubReactor core,HubReactorPlan.Author author,
                             ZenithSeries series,IGrid waitingGrid) {
        var plan=core.progress();
        int side=plan==null?-1:plan.side(core.settings.node());
        if (side<0 || !plan.site.gui() || plan.site.paused()) return new Advice(BLOCKED,"Сбор закрыт. Дождись открытия проекта.");
        if (!plan.site.demo() && !plan.complete() && author==null)
            return new Advice(WAITING,"Проверяем состав команды FTB. Подожди немного.");
        String problem=series.weightProblem(plan);
        if (!problem.isEmpty()) return new Advice(BLOCKED,problem);
        boolean changed=false, exhausted=false, filled=false, eligible=false, stocked=false;
        for (var parcel:series.parcels()) {
            if (parcel.target().equals(plan.site.id())) {
                int index=plan.rows.indexOf(parcel.requirement());
                if (index<0) continue;
                if (plan.acceptable(side,index)<=0) { filled=true; continue; }
                if (!plan.site.demo()) {
                    var q=core.quota(player.getUUID(),author,index);
                    if (q==null) return new Advice(WAITING,"Обновляем дневные квоты. Подожди немного.");
                    if (q.changed()) { changed=true; continue; }
                    if (q.left()<=0) { exhausted=true; continue; }
                }
            } else if (core.expeditions.limitBulk(player,parcel.target(),parcel.requirement(),side,HubReactorRules.CAP)<=0) continue;
            if (waitingGrid==null) return null;
            eligible=true;
            var key=Device.key(parcel.actual());
            if (key==null) return new Advice(BLOCKED,"Ресурс изменился. Отмени серию и выбери груз заново.");
            if (waitingGrid.getStorageService().getCachedInventory().get(key)>0) { stocked=true; break; }
        }
        if (!eligible) return closed(changed,exhausted,filled);
        return waitingFor(stocked,waitingGrid.getEnergyService().getStoredPower()>0);
    }

    private static Advice flight(boolean pending) {
        return new Advice(FLIGHT,pending?"Груз на проверке. Дождись подтверждения.":"Платформа в пути. Дождись окончания рейса.");
    }

    static Advice closed(boolean changed,boolean exhausted,boolean filled) {
        if (changed) return new Advice(BLOCKED,"Состав команды изменился. Новая квота в 00:00 МСК.");
        if (exhausted) return new Advice(BLOCKED,"Дневная квота исчерпана. Новая квота в 00:00 МСК.");
        return new Advice(BLOCKED,filled?"Цель уже достигнута. Выбери другой груз."
                :"Проект или состав ресурсов изменился. Выбери груз заново.");
    }

    static Advice waitingFor(boolean stocked,boolean powered) {
        if (!powered) return new Advice(WAITING,"Нет запаса энергии МЭ-сети. Проверь питание.");
        return new Advice(WAITING,stocked?"Запас есть. Проверь питание и доступ к извлечению из МЭ-сети."
                :"В МЭ-сети нет нужного груза. Пополни запас для следующего рейса.");
    }
}
