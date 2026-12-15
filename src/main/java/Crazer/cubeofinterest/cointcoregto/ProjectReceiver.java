package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.industry.ZenithMachine;
import com.gregtechceu.gtceu.api.machine.MetaMachine;
import appeng.api.config.Actionable;
import appeng.api.networking.*;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.storage.StorageHelper;
import appeng.api.util.AECableType;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.GameType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.*;

import static Crazer.cubeofinterest.cointcoregto.ProjectReceiverNetwork.*;

/** The port is the network endpoint. Only an explicitly armed order schedules a further tick. */
public final class ProjectReceiver extends Block implements EntityBlock {
    ProjectReceiver() { super(Properties.of().strength(4,8).sound(SoundType.METAL).lightLevel(s->6)); }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) { return new Device(pos,state); }
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity placer,ItemStack stack) {
        if (placer instanceof ServerPlayer player && level.getBlockEntity(pos) instanceof Device device) {
            device.owner=player.getUUID();
            device.node.setOwningPlayer(player);
            device.setChanged();
        }
    }

    @Override public InteractionResult use(BlockState state,Level level,BlockPos pos,Player user,InteractionHand hand,BlockHitResult hit) {
        if (user instanceof ServerPlayer player && level.getBlockEntity(pos) instanceof Device device)
            device.interact(player,null);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override public void tick(BlockState state,ServerLevel world,BlockPos pos,RandomSource random) {
        if (world.getBlockEntity(pos) instanceof Device device) device.continueOrder(world);
    }

    public static void openZenith(ServerPlayer player, ZenithMachine machine) {
        var level = player.serverLevel();
        var port = machine.receiverPos();
        if (machine.getLevel()!=level || !machine.isFormed() || !level.hasChunkAt(port)
                || !(level.getBlockEntity(port) instanceof Device device) || device.zenith()!=machine) {
            player.sendSystemMessage(Component.literal("Зенит · Проверь конструкцию и МЭ-приёмник справа от контроллера."));
            return;
        }
        device.interact(player,null);
    }

    private static Device port(ZenithMachine machine) {
        var level=machine.getLevel();
        var pos=machine.receiverPos();
        return level!=null && level.hasChunkAt(pos) && level.getBlockEntity(pos) instanceof Device d ? d : null;
    }

    public static int flightTicks(ZenithMachine machine) {
        var device=port(machine);
        return device==null ? 0 : device.flightTicks();
    }

    public static ZenithTier flightTier(ZenithMachine machine) {
        var device=port(machine);
        if (device!=null && device.flightTicks()>0) return device.airborne;
        return Objects.requireNonNullElse(ZenithTier.at(machine.tierIndex()),ZenithTier.LUV);
    }

    public static int flightLoads(ZenithMachine machine) {
        var device=port(machine);
        return device==null || device.flightTicks()==0 ? 1 : device.inFlight;
    }

    private record Line(HubReactorMaterial requirement,String actual,UUID target,int left,long stock) {}
    private record Session(UUID token,long expires,IGrid grid,List<Line> lines,HubReactorEscrow.Refund refund,
                           ZenithMachine zenith,ZenithTier tier) {}

    private record Parcel(Line line,int left,int rate) {}
    private record Transfer(AEKey key, HubReactorPlan.Delivery op) {}
    // Deliberately transient. Unloading the port or disconnecting the author revokes unattended access.
    private record Order(int playerId, IGrid grid, ZenithMachine machine, ZenithTier tier, List<Parcel> parcels) {}

    static final class Device extends BlockEntity implements IInWorldGridNodeHost, IActionHost {
        private UUID owner;
        private long flightEnd;
        private ZenithTier airborne=ZenithTier.LUV;
        private int inFlight=1;
        private Order order;
        private final Map<UUID,Session> sessions=new HashMap<>();
        private final IManagedGridNode node=GridHelper.createManagedNode(this,new IGridNodeListener<Device>() {
            @Override public void onSaveChanges(Device device,IGridNode gridNode) { device.setChanged(); }
        }).setTagName("projectNode").setInWorldNode(true).setExposedOnSides(EnumSet.allOf(Direction.class))
                .setFlags(GridFlags.REQUIRE_CHANNEL).setIdlePowerUsage(1.0).setVisualRepresentation(ProjectContent.ITEM.get());

        Device(BlockPos pos,BlockState state) { super(ProjectContent.TYPE.get(),pos,state); }

        private ZenithMachine zenith() {
            for (var dir:Direction.Plane.HORIZONTAL) {
                var pos=worldPosition.relative(dir);
                if (level.hasChunkAt(pos) && MetaMachine.getMachine(level.getBlockEntity(pos)) instanceof ZenithMachine machine
                        && machine.receiverPos().equals(worldPosition)) return machine;
            }
            return null;
        }

        int flightTicks() {
            return level==null ? 0 : (int)Math.max(0,Math.min(airborne.ticks(),flightEnd-level.getGameTime()));
        }

        // This is a visual and launch cooldown only. The existing receipt is the sole source
        // of credit and refunds, even when the structure unloads or breaks during the ascent.
        private void launch(ZenithTier tier,int loads) {
            airborne=tier;
            inFlight=loads;
            flightEnd=level.getGameTime()+tier.ticks();
            setChanged();
            level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS);
        }

        private void writeFlight(CompoundTag tag) {
            if (flightTicks()==0) return;
            tag.putLong("ZenithEnd",flightEnd);
            tag.putByte("ZenithTier",(byte)airborne.ordinal());
            tag.putByte("ZenithLoads",(byte)inFlight);
        }
        @Override public CompoundTag getUpdateTag() {
            var tag=new CompoundTag();
            writeFlight(tag);
            return tag;
        }
        @Override public void handleUpdateTag(CompoundTag tag) {
            flightEnd=tag.getLong("ZenithEnd");
            airborne=Objects.requireNonNullElse(ZenithTier.at(tag.getByte("ZenithTier")),ZenithTier.LUV);
            inFlight=Math.max(1,Math.min(airborne.slots(),tag.getByte("ZenithLoads")));
        }
        @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
            return ClientboundBlockEntityDataPacket.create(this);
        }
        @Override public void onDataPacket(Connection connection,ClientboundBlockEntityDataPacket packet) {
            if (packet.getTag()!=null) handleUpdateTag(packet.getTag());
        }

        @Override public void onLoad() {
            super.onLoad();
            if (level!=null && !level.isClientSide && !node.isReady()) node.create(level,worldPosition);
        }
        private void detach() {
            order=null;
            sessions.clear();
            if (node.isReady()) node.destroy();
        }
        @Override public void setRemoved() { detach();super.setRemoved(); }
        @Override public void onChunkUnloaded() { detach();super.onChunkUnloaded(); }
        @Override public IGridNode getGridNode(Direction side) { return node.getNode(); }
        @Override public IGridNode getActionableNode() { return node.getNode(); }
        @Override public AECableType getCableConnectionType(Direction side) { return AECableType.SMART; }
        @Override protected void saveAdditional(CompoundTag tag) {
            super.saveAdditional(tag);
            if (owner!=null) tag.putUUID("Owner",owner);
            writeFlight(tag);
            node.saveToNBT(tag);
        }
        @Override public void load(CompoundTag tag) {
            super.load(tag);
            owner=tag.hasUUID("Owner")?tag.getUUID("Owner"):null;
            handleUpdateTag(tag);
            node.loadFromNBT(tag);
        }

        private boolean permitted(ServerPlayer player) {
            if (owner==null || !player.isAlive() || player.isSpectator() || isRemoved() || level!=player.level()
                    || !worldPosition.closerToCenterThan(player.position(),7)) return false;
            if (owner.equals(player.getUUID())) return true;
            var api=FTBTeamsAPI.api();
            if (!api.isManagerLoaded() || api.getManager().getServer()!=player.server) return false;
            var team=api.getManager().getTeamForPlayer(player).orElse(null);
            return team!=null && team.isPartyTeam() && team.isValid() && team.getMembers().contains(owner)
                    && team.getMembers().contains(player.getUUID());
        }

        private static AEKey key(String id) {
            var name=ResourceLocation.tryParse(HubReactorMaterial.registryId(id));
            if (name==null) return null;
            if (HubReactorMaterial.liquid(id)) {
                var fluid=ForgeRegistries.FLUIDS.getValue(name);
                return fluid==null || fluid==Fluids.EMPTY || !fluid.defaultFluidState().isSource()?null:AEFluidKey.of(fluid);
            }
            var item=ForgeRegistries.ITEMS.getValue(name);
            if (item==null) return null;
            var stack=new ItemStack(item);
            return id.equals(HubReactorEscrow.item(stack))?AEItemKey.of(stack):null;
        }

        // Resolve only the requested resource and its explicit aliases, never scan the entire grid.
        private Line line(IGrid grid,HubReactorMaterial mat,UUID target,int left) {
            var inventory=grid.getStorageService().getCachedInventory();
            var primary=key(mat.id());
            String actual=mat.id();
            long count=primary==null?0:Math.max(0,inventory.get(primary));
            if (mat.id().equals(HubReactorMaterial.STEEL)) {
                var other=key(HubReactorMaterial.OTHER_STEEL);
                if (other!=null && inventory.get(other)>count) {
                    count=inventory.get(other);
                    actual=HubReactorMaterial.OTHER_STEEL;
                }
            }
            if (!mat.tag().isEmpty()) {
                var tag=net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ITEM,
                        ResourceLocation.tryParse(mat.tag()));
                for (var holder:net.minecraft.core.registries.BuiltInRegistries.ITEM.getTagOrEmpty(tag)) {
                    var item=holder.value();
                    long n=inventory.get(AEItemKey.of(item));
                    if (n<=count) continue;
                    String alias=HubReactorEscrow.item(new ItemStack(item));
                    if (!alias.isEmpty() && HubReactorMaterial.valid(alias)) {
                        count=n;
                        actual=alias;
                    }
                }
            }
            return new Line(mat,actual,target,left,count);
        }

        void interact(ServerPlayer player,Request request) {
            var core=HubReactor.get(player.server);
            if (core==null || core.settings.lobby() || !supported(player)) {
                tell(player,"Для приёмника нужен клиент и игровой сервер с поддержкой МЭ-поставок.");
                return;
            }
            if (!permitted(player)) { tell(player,"Приёмник доступен владельцу и его команде FTB.");return; }
            var zenith=zenith();
            var parts=zenith!=null && zenith.isFormed() ? zenith.inspectModules() : null;
            var tier=parts==null ? null : ZenithTier.at(parts.tierIndex());
            boolean isOwner=owner.equals(player.getUUID());
            var refund=HubReactorEscrow.refund(player);
            if (tier==null) {
                order=null;
                // Old receipts, and refunds after demolition, must remain recoverable.
                if (refund==null || !owner.equals(refund.owner())) {
                    sessions.remove(player.getUUID());
                    tell(player,"МЭ-приёмник работает только в собранном «Зените». Проверь схему в EMI.");
                    return;
                }
            }
            var grid=node.getGrid();
            if (grid==null || !node.isOnline()) {
                sessions.remove(player.getUUID());
                order=null;
                tell(player,"Нет связи с МЭ-сетью. Проверь кабель, питание и свободный канал.");
                return;
            }
            long now=core.clock();
            sessions.entrySet().removeIf(e->e.getValue().expires()<now);
            String message="";
            if (request!=null) {
                var session=sessions.get(player.getUUID());
                if (session==null || !session.token.equals(request.token())) {
                    tell(player,"Открой приёмник заново.");return;
                }
                sessions.remove(player.getUUID());
                try {
                    if (request.action()==STOP && isOwner) {
                        order=null;
                        message="Автоотправка остановлена.";
                    } else if (session.grid!=grid) message="Сеть изменилась. Проверь остатки.";
                    else if (request.action()==RETURN) message=restore(player,session);
                    else if (request.action()==DISPATCH) {
                        if (tier==null || zenith!=session.zenith || tier!=session.tier)
                            message="Конструкция изменилась. Проверь груз.";
                        else if (flightTicks()>0 || order!=null) message="Зенит · Дождись возвращения платформы.";
                        else message=dispatch(player,core,session,request);
                    }
                } catch (RuntimeException | LinkageError error) {
                    report(error);
                    message="Ошибка поставки. Проверь состояние приёмника.";
                }
            }
            var plan=core.progress();
            var rows=new ArrayList<Row>();
            var lines=new ArrayList<Line>();
            int side=plan==null?-1:plan.side(core.settings.node());
            refund=HubReactorEscrow.refund(player);
            String blocked=core.blocked(player);
            int remaining=flightTicks();
            if (tier==null) blocked="Доступен только возврат. Собери «Зенит».";
            else if (order!=null) blocked="Активна автоотправка.";
            else if (remaining>0) blocked="Зенит · Рейс выполняется.";
            else if (plan==null || !plan.site.gui() || side<0) blocked="Нет активного проекта.";
            if (refund!=null) blocked=owner.equals(refund.owner())?"Сначала верни остаток в МЭ-сеть.":"Остаток ждёт в приёмнике прежнего владельца.";
            String title="Нет активного проекта";
            if (tier!=null && plan!=null && plan.site.gui() && side>=0) {
                title=plan.project.title;
                for (int i=0;i<plan.rows.size();i++) {
                    var m=plan.rows.get(i);
                    var l=line(grid,m,plan.site.id(),plan.remaining(side,i));
                    lines.add(l);
                    rows.add(new Row(l.actual,l.left,l.stock,false));
                }
                var cargo=core.expeditions.panel(player.getUUID());
                if (cargo!=null && cargo.phase()==HubReactorExpedition.Phase.LOAD) {
                    for (int i=0;i<cargo.size();i++) {
                        var m=cargo.rules().bill(cargo.route()).get(i);
                        var l=line(grid,m,cargo.mission(),cargo.remaining(plan.site.demo(),side,i));
                        lines.add(l);
                        rows.add(new Row(l.actual,l.left,l.stock,true));
                    }
                }
            }
            var token=UUID.randomUUID();
            sessions.put(player.getUUID(),new Session(token,now+1200,grid,List.copyOf(lines),refund,zenith,tier));
            String hint="";
            if (tier!=null && tier!=ZenithTier.MAX && parts.missingPos()!=null) {
                var id=ForgeRegistries.BLOCKS.getKey(parts.missingBlock());
                hint=ZenithTier.at(tier.ordinal()+1).label()+"  ·  "+id+"  ·  "+parts.missingPos().toShortString();
            }
            send(player,new Panel(worldPosition,token,title,side,rows,message.isEmpty()?blocked:message,blocked.isEmpty(),
                    refund!=null && owner.equals(refund.owner())?refund.resource():"",refund==null?0:refund.units(),
                    tier==null?ZenithTier.LUV:tier,remaining,isOwner,order==null?0:order.parcels.size(),hint));
        }

        private void report(Throwable error) {
            org.apache.logging.log4j.LogManager.getLogger("CointCoreGTO:ProjectME")
                    .error("ME transaction failed at {}",worldPosition,error);
        }

        private String restore(ServerPlayer player,Session session) {
            var source=IActionSource.ofPlayer(player,this);
            var storage=session.grid.getStorageService().getInventory();
            var energy=session.grid.getEnergyService();
            var refund=session.refund;
            if (refund==null || !owner.equals(refund.owner()) || !refund.equals(HubReactorEscrow.refund(player))
                    || !HubReactor.canUseInventory(player) || player.gameMode.getGameModeForPlayer()!=net.minecraft.world.level.GameType.SURVIVAL) return "Возврат сейчас недоступен.";
            var key=key(refund.resource());
            if (key==null) return "Неизвестный ресурс для возврата.";
            int restored=HubReactorEscrow.restore(player,refund,()->Math.toIntExact(
                    StorageHelper.poweredInsert(energy,storage,key,refund.units(),source,Actionable.MODULATE)));
            return restored==0?"Проверь свободное место и питание МЭ-сети.":"Возвращено в МЭ-сеть · "+restored;
        }

        private String dispatch(ServerPlayer player,HubReactor core,Session session,Request request) {
            var denied=core.blocked(player);
            if (!denied.isEmpty()) return denied;
            if (session.refund!=null || HubReactorEscrow.refund(player)!=null) return "Сначала верни остаток.";
            if (request.automatic() && (!session.tier.automatic() || !owner.equals(player.getUUID())))
                return "Автоотправку настраивает владелец, начиная с UEV.";
            if (request.loads().size()>session.tier.slots()) return "Слишком много грузов для этого яруса.";
            var parcels=new ArrayList<Parcel>();
            var seen=new HashSet<String>();
            for (var load:request.loads()) {
                if (load.index()>=session.lines.size()) return "Проверь строку.";
                var line=session.lines.get(load.index());
                if (!seen.add(line.actual)) return "Один ресурс можно выбрать только один раз за рейс.";
                if (load.perFlight()>session.tier.capacity(line.actual)) return "Превышена вместимость секции.";
                if (load.amount()>line.left || load.perFlight()>line.stock) return "Проверь квоту и наличие груза.";
                parcels.add(new Parcel(line,load.amount(),load.perFlight()));
            }
            return fly(player,core,new Order(player.getId(),session.grid,session.zenith,session.tier,List.copyOf(parcels)),
                    request.automatic(),false);
        }

        // A series pins the dimension, network, player session, project IDs, exact resource
        // IDs and total budget from the first quote. No persistent or offline extraction.
        private void continueOrder(ServerLevel world) {
            var current=order;
            if (current==null) return;
            order=null;
            var player=world.getServer().getPlayerList().getPlayer(owner);
            if (player==null || player.getId()!=current.playerId || player.hasDisconnected()
                    || player.level()!=world || !player.isAlive() || player.isRemoved()
                    || player.gameMode.getGameModeForPlayer()!=GameType.SURVIVAL) return;
            try {
                var core=HubReactor.get(player.server);
                if (core==null || !supported(player) || !node.isOnline() || current.grid!=node.getGrid()
                        || current.machine!=zenith() || !current.machine.isFormed()
                        || current.machine.tierIndex()!=current.tier.ordinal() || HubReactorEscrow.refund(player)!=null) {
                    tell(player,"Зенит · Автоотправка остановлена. Проверь конструкцию, сеть и возвраты.");
                    return;
                }
                if (flightTicks()>0 || core.cooling(owner) || HubReactorEscrow.pending(player) || !HubReactor.canUseInventory(player)) {
                    schedule(current,Math.max(20,flightTicks()));
                    return;
                }
                var denied=core.blocked(player);
                if (!denied.isEmpty()) {
                    tell(player,"Зенит · Автоотправка остановлена. "+denied);
                    return;
                }
                String result=fly(player,core,current,true,true);
                if (order==null) tell(player,"Зенит · Автоотправка завершена. "+result);
            } catch (RuntimeException | LinkageError failure) {
                report(failure);
                tell(player,"Зенит · Автоотправка остановлена. Проверь груз.");
            }
        }

        private void schedule(Order next,int delay) {
            order=next;
            level.scheduleTick(worldPosition,getBlockState().getBlock(),delay);
        }

        private String fly(ServerPlayer player,HubReactor core,Order trip,boolean automatic,boolean repeat) {
            var plan=core.progress();
            if (plan==null || !plan.site.gui()) return "Нет активного проекта.";
            int side=plan.side(core.settings.node());
            if (side<0) return "Проверь сервер.";
            var source=IActionSource.ofPlayer(player,this);
            var grid=trip.grid;
            var storage=grid.getStorageService().getInventory();
            var energy=grid.getEnergyService();
            var author=HubReactorTeams.capture(player);
            var transfers=new ArrayList<Transfer>();
            var next=new ArrayList<Parcel>();
            for (var parcel:trip.parcels) {
                var l=parcel.line;
                int index=plan.rows.indexOf(l.requirement);
                int left=l.target.equals(plan.site.id()) ?
                        (index>=0 ? plan.remaining(side,index) : 0)
                        : core.expeditions.limitBulk(player,l.target,l.requirement,side,HubReactorRules.CAP);
                if (left==0 && repeat) continue;
                if (left<parcel.left && !repeat) return "Квота изменилась. Проверь количество.";
                var key=key(l.actual);
                if (key==null || key instanceof AEItemKey item && !HubReactorEscrow.matches(l.requirement,l.actual,item.toStack()))
                    return "Ресурс изменился.";
                int budget=Math.min(left,parcel.left);
                int n=Math.min(parcel.rate,budget);
                long available=StorageHelper.poweredExtraction(energy,storage,key,n,source,Actionable.SIMULATE);
                if (available!=n) {
                    if (!repeat) return "Не хватает доступных ресурсов или энергии МЭ-сети.";
                    n=(int)Math.max(0,Math.min(available,n));
                }
                if (n>0) {
                    var op=new HubReactorPlan.Delivery(UUID.randomUUID(),l.target,player.getUUID(),core.settings.node(),
                            l.actual,n,author,l.requirement.id(),l.requirement.tag(),true);
                    transfers.add(new Transfer(key,op));
                }
                if (automatic && budget>n) next.add(new Parcel(l,budget-n,parcel.rate));
            }
            if (transfers.isEmpty()) {
                if (!next.isEmpty()) schedule(new Order(trip.playerId,grid,trip.machine,trip.tier,List.copyOf(next)),60);
                return next.isEmpty()?"Квоты закрыты.":"Ожидание груза.";
            }
            int loads=0;
            boolean partial=false;
            try {
                for (var transfer:transfers) {
                    var op=transfer.op;
                    int taken=HubReactorEscrow.takeNetwork(player,op,owner,()->Math.toIntExact(
                            StorageHelper.poweredExtraction(energy,storage,transfer.key,op.amount(),source,Actionable.MODULATE)),loads==0);
                    if (taken>0) loads++;
                    // Stored energy or stock may change between simulation and extraction.
                    // Preserve earlier debits and never repeat a partially filled order automatically.
                    if (taken!=op.amount()) { partial=true;break; }
                }
            } finally {
                if (loads>0) {
                    launch(trip.tier,loads);
                    core.submit(player);
                }
            }
            if (loads==0) return "Сеть не выдала ресурс.";
            if (partial) return "Груз принят частично. Проверь остатки.";
            if (!next.isEmpty()) schedule(new Order(trip.playerId,grid,trip.machine,trip.tier,List.copyOf(next)),trip.tier.ticks());
            return "На проверке · "+loads+" поз. · "+trip.tier.label();
        }

        private static void tell(ServerPlayer player,String text) { player.sendSystemMessage(Component.literal(text)); }
    }
}
