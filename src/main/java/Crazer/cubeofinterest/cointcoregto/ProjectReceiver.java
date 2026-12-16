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

import Crazer.cubeofinterest.cointcoregto.ZenithSeries.Parcel;

import static Crazer.cubeofinterest.cointcoregto.ProjectReceiverNetwork.*;

/** The port is the network endpoint. Only an explicitly armed order schedules a further tick. */
public final class ProjectReceiver extends Block implements EntityBlock {
    ProjectReceiver() { super(Properties.of().strength(4,8).sound(SoundType.METAL).lightLevel(s->6)); }
    @Override public BlockEntity newBlockEntity(BlockPos pos,BlockState state) { return new Device(pos,state); }
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState state,LivingEntity placer,ItemStack stack) {
        if (placer instanceof ServerPlayer player && level.getBlockEntity(pos) instanceof Device device) {
            device.setOwner(player.getUUID());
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
        if (machine.getLevel()!=level || !level.hasChunkAt(port)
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
                           ZenithMachine zenith,ZenithTier tier,UUID seriesId) {}

    private record Transfer(AEKey key, HubReactorPlan.Delivery op) {}
    // Deliberately transient. Unloading the port or disconnecting the author revokes unattended access.
    private record Authorization(int playerId, IGrid grid, ZenithMachine machine) {}

    static final class Device extends BlockEntity implements IInWorldGridNodeHost, IActionHost {
        private UUID owner;
        private boolean loaded;
        private ZenithTier inspectedTier;
        // For the owner overview only. No expired order or permission is retained.
        private String lastClosure;
        private long flightEnd;
        private ZenithTier airborne=ZenithTier.LUV;
        private int inFlight=1;
        private ZenithSeries series;
        private Authorization authorization;
        private boolean waiting;
        private String pauseReason="";
        private final Map<UUID,Session> sessions=new HashMap<>();
        private final IManagedGridNode node=GridHelper.createManagedNode(this,new IGridNodeListener<Device>() {
            @Override public void onGridChanged(Device device,IGridNode gridNode) {
                if (device.authorization!=null)
                    device.pause("Сеть изменилась. Проверь подключение.");
            }
            @Override public void onStateChanged(Device device,IGridNode gridNode,IGridNodeListener.State reason) {
                if (device.authorization!=null && !gridNode.isOnline()) device.pause("МЭ-сеть отключена.");
            }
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

        boolean visibleTo(ServerPlayer player) {
            return loaded && !isRemoved() && player.getUUID().equals(owner)
                    && level instanceof ServerLevel world && world.getServer()==player.server
                    && ZenithDiagnostics.loadedAt(world,worldPosition)==this;
        }

        int diagnosticPriority() {
            if (series!=null) return authorization==null || waiting ? 0 : 1;
            return flightTicks()>0 ? 2 : 3;
        }

        // Never run checkAuthorization, schedule a tick or rescan module towers for an overview.
        // The tier is the order's requirement or the last actual controller inspection.
        HubReactorZenith.Port diagnostic(ServerPlayer player,HubReactor core,HubReactorPlan.Author author) {
            int ticks=flightTicks();
            var tier=ticks>0 ? airborne : series!=null ? series.tier() : inspectedTier;
            var parcels=series==null ? List.<HubReactorZenith.Parcel>of() : series.parcels().stream()
                    .map(p->new HubReactorZenith.Parcel(p.actual(),p.left(),p.rate())).toList();
            var advice=ZenithDiagnostics.inspect(player,core,author,this,node,series,lastClosure,waiting,ticks);
            return new HubReactorZenith.Port(ZenithDiagnostics.dimension(this),
                    worldPosition.getX(),worldPosition.getY(),worldPosition.getZ(),tier==null?"—":tier.label(),
                    advice.status(),advice.reason(),ticks,parcels);
        }

        String pausedFor(ServerPlayer player,IGrid grid,ZenithMachine machine) {
            if (authorization==null) return pauseReason.isEmpty()?"Серия приостановлена.":pauseReason;
            if (authorization.playerId!=player.getId() || player.hasDisconnected() || player.level()!=level
                    || !player.isAlive() || player.isRemoved() || player.gameMode.getGameModeForPlayer()!=GameType.SURVIVAL)
                return "Владелец вышел, сменил измерение или режим.";
            if (authorization.grid!=grid || authorization.machine!=machine) return "Сеть или контроллер изменились.";
            return "";
        }

        // This is a visual and launch cooldown only. The existing receipt is the sole source
        // of credit and refunds, even when the structure unloads or breaks during the ascent.
        private void launch(ZenithTier tier,int loads) {
            lastClosure=null;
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
            if (level instanceof ServerLevel world) {
                loaded=true;
                ZenithDiagnostics.track(world,owner,this);
            }
        }
        private void setOwner(UUID next) {
            if (Objects.equals(owner,next)) return;
            if (loaded && level instanceof ServerLevel world) {
                ZenithDiagnostics.untrack(world,owner,this);
                ZenithDiagnostics.track(world,next,this);
            }
            owner=next;
            inspectedTier=null;
            lastClosure=null;
        }
        private void detach() {
            if (loaded && level instanceof ServerLevel world) ZenithDiagnostics.untrack(world,owner,this);
            loaded=false;
            inspectedTier=null;
            lastClosure=null;
            pause("Приёмник был выгружен.");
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
            if (series!=null) tag.put("ZenithSeries",series.save(owner));
            node.saveToNBT(tag);
        }
        @Override public void load(CompoundTag tag) {
            super.load(tag);
            setOwner(tag.hasUUID("Owner")?tag.getUUID("Owner"):null);
            inspectedTier=null;
            lastClosure=null;
            handleUpdateTag(tag);
            series=null;
            authorization=null;
            if (tag.contains("ZenithSeries")) {
                try {
                    series=ZenithSeries.load(tag.getCompound("ZenithSeries"),owner);
                    pauseReason="После загрузки нужно подтверждение владельца.";
                } catch (RuntimeException invalid) {
                    report(invalid);
                }
            }
            node.loadFromNBT(tag);
        }

        private boolean permitted(ServerPlayer player) {
            if (owner.equals(player.getUUID())) return true;
            var api=FTBTeamsAPI.api();
            if (!api.isManagerLoaded() || api.getManager().getServer()!=player.server) return false;
            var team=api.getManager().getTeamForPlayer(player).orElse(null);
            return team!=null && team.isPartyTeam() && team.isValid() && team.getMembers().contains(owner)
                    && team.getMembers().contains(player.getUUID());
        }

        static AEKey key(String id) {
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
            if (owner==null || !player.isAlive() || player.isSpectator() || isRemoved() || level!=player.level()
                    || !worldPosition.closerToCenterThan(player.position(),7)) return;
            long now=core.clock();
            // Reject replays before inspecting the eight towers or touching the storage grid.
            Session session=null;
            if (request!=null) {
                session=sessions.get(player.getUUID());
                if (session==null || !session.token.equals(request.token())) {
                    tell(player,"Открой приёмник заново.");return;
                }
                sessions.remove(player.getUUID());
            }
            sessions.entrySet().removeIf(e->e.getValue().expires()<=now);
            boolean expired=session!=null && session.expires()<=now;
            var refund=HubReactorEscrow.refund(player);
            boolean returnOnly=!permitted(player);
            if (returnOnly && (refund==null || !owner.equals(refund.owner()))) {
                tell(player,"Приёмник доступен владельцу и его команде FTB.");return;
            }
            // A former teammate can return their own outstanding receipt to its original owner.
            // Never disclose the grid, active order, stock, upgrade details or a debit quote here.
            if (returnOnly) {
                var connected=node.isOnline()?node.getGrid():null;
                if (connected==null) { tell(player,"Нет связи с МЭ-сетью.");return; }
                String notice="Доступен только возврат прежнему владельцу.";
                if (!expired && request!=null && request.action()==RETURN && connected==session.grid) {
                    try {
                        notice=restore(player,session);
                    } catch (RuntimeException | LinkageError failure) {
                        report(failure);
                        notice="Ошибка возврата. Проверь состояние приёмника.";
                    }
                }
                refund=HubReactorEscrow.refund(player);
                boolean ready=refund!=null && owner.equals(refund.owner()) && !HubReactorEscrow.pending(player);
                var token=UUID.randomUUID();
                sessions.put(player.getUUID(),new Session(token,now+1200,connected,List.of(),ready?refund:null,null,null,null));
                send(player,new Panel(worldPosition,token,"Возврат",-1,List.of(),notice,false,
                        ready?refund.resource():"",ready?refund.units():0,ZenithTier.LUV,0,false,null,"",
                        request==null?null:request.token()));
                return;
            }
            var zenith=zenith();
            String limit=zenith==null ? "" : ZenithLimit.access(player,zenith,owner,flightTicks()==0).reason();
            var parts=limit.isEmpty() && zenith!=null && zenith.hasAssembledFrame() ? zenith.inspectModules() : null;
            var tier=parts==null ? null : ZenithTier.at(parts.tierIndex());
            inspectedTier=tier;
            boolean isOwner=owner.equals(player.getUUID());
            var grid=node.isOnline()?node.getGrid():null;
            checkAuthorization(player.serverLevel(),zenith,tier,grid);
            // The owner can still inspect or cancel an unsent order if power or a tower is lost.
            if (series==null && (tier==null && (refund==null || !owner.equals(refund.owner())) || grid==null)) {
                sessions.remove(player.getUUID());
                tell(player,!limit.isEmpty() ? limit : grid==null ? "Нет связи с МЭ-сетью. Проверь кабель, питание и свободный канал."
                        : "МЭ-приёмник работает только в собранном «Зените». Проверь схему в EMI.");
                return;
            }
            String message=expired?"Данные обновлены. Проверь груз и подтверди ещё раз.":"";
            if (request!=null && !expired) {
                try {
                    if (request.action()==STOP || request.action()==PAUSE || request.action()==RESUME) {
                        if (!isOwner || series==null || !series.id().equals(session.seriesId))
                            message="Проверь текущую серию и владельца.";
                        else if (request.action()==STOP) {
                            clearSeries();
                            message="Серия отменена. Отправленный груз остаётся в пути.";
                        } else if (request.action()==PAUSE) {
                            pause("Приостановлено владельцем.");
                        } else if (authorization==null) {
                            if (session.grid!=grid || session.zenith!=zenith || session.tier!=tier)
                                message="Проверь подключение и конструкцию ещё раз.";
                            else {
                                message=limit.isEmpty()?resumeBlock(player,core,tier,grid):limit;
                                if (message.isEmpty()) {
                                    authorization=new Authorization(player.getId(),grid,zenith);
                                    waiting=false;
                                    pauseReason="";
                                    schedule(Math.max(1,flightTicks()));
                                }
                            }
                        }
                    } else if (request.action()!=REFRESH) {
                        if (grid==null || session.grid!=grid) message="Сеть изменилась. Проверь остатки.";
                        else if (request.action()==RETURN) message=restore(player,session);
                        else if (request.action()==DISPATCH) {
                            if (tier==null || zenith!=session.zenith || tier!=session.tier)
                                message="Конструкция изменилась. Проверь груз.";
                            else if (flightTicks()>0 || series!=null || session.seriesId!=null)
                                message="Зенит · Дождись возвращения платформы.";
                            else message=dispatch(player,core,session,request);
                        }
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
            Manifest manifest=null;
            if (series!=null) {
                String reason=!limit.isEmpty()?limit:authorization==null ? resumeBlock(player,core,tier,grid) : "";
                State state=authorization!=null ? (waiting ? State.WAITING : State.ACTIVE)
                        : reason.isEmpty() ? State.PAUSED : State.BLOCKED;
                manifest=new Manifest(state,series.tier(),series.parcels().stream()
                        .map(p->new Pending(p.actual(),p.left(),p.rate(),p.requirement().weight(),p.requirement().minTier())).toList());
                blocked=switch (state) {
                    case PAUSED -> pauseReason.isEmpty()?"Серия приостановлена.":pauseReason;
                    case BLOCKED -> reason;
                    case WAITING -> "Ожидание запаса или энергии МЭ-сети.";
                    case ACTIVE -> "Автоотправка активна.";
                };
            } else if (tier==null) blocked="Доступен только возврат. Собери «Зенит».";
            else if (grid==null) blocked="МЭ-сеть отключена.";
            else if (remaining>0) blocked="Зенит · Рейс выполняется.";
            else if (plan==null || !plan.site.gui() || side<0) blocked="Нет активного проекта.";
            boolean refundable=refund!=null && grid!=null && owner.equals(refund.owner()) && !HubReactorEscrow.pending(player);
            if (refund!=null) {
                if (!owner.equals(refund.owner())) blocked="Остаток ждёт в приёмнике прежнего владельца.";
                else if (HubReactorEscrow.pending(player)) blocked="Возврат после проверки остальных позиций.";
                else if (refundable) blocked="Сначала верни остаток в МЭ-сеть.";
            }
            String title=series!=null?"Серия · "+series.tier().label():"Нет активного проекта";
            if (series==null && grid!=null && tier!=null && plan!=null && plan.site.gui() && side>=0) {
                title=plan.project.title;
                if (plan.phased()) {
                    int phase=plan.phase();
                    title=phase==HubReactorPhase.ALL.size() ? "Аврора · сбор завершён"
                            : "Аврора · "+HubReactorPhase.ALL.get(phase).label();
                }
                var author=core.contributor(player);
                boolean daily=author!=null && HubReactorNetwork.supportsDaily(player);
                for (int i=0;i<plan.rows.size();i++) {
                    if (!plan.open(i)) continue;
                    var m=plan.rows.get(i);
                    var q=author==null?null:core.quota(player.getUUID(),author,i);
                    int left=plan.remaining(side,i);
                    var l=line(grid,m,plan.site.id(),q==null?left:Math.min(left,q.left()));
                    lines.add(l);
                    rows.add(new Row(l.actual,l.left,l.stock,false,daily?q:null,m.weight(),m.minTier()));
                }
                var cargo=core.expeditions.panel(player.getUUID());
                if (cargo!=null && cargo.phase()==HubReactorExpedition.Phase.LOAD) {
                    for (int i=0;i<cargo.size();i++) {
                        var m=cargo.rules().bill(cargo.route()).get(i);
                        var l=line(grid,m,cargo.mission(),cargo.remaining(plan.site.demo(),side,i));
                        lines.add(l);
                        rows.add(new Row(l.actual,l.left,l.stock,true,null,m.weight(),m.minTier()));
                    }
                }
            }
            var token=UUID.randomUUID();
            sessions.put(player.getUUID(),new Session(token,now+1200,grid,List.copyOf(lines),refund,zenith,tier,series==null?null:series.id()));
            String hint="";
            if (tier!=null && tier!=ZenithTier.MAX && parts.missingPos()!=null) {
                var id=ForgeRegistries.BLOCKS.getKey(parts.missingBlock());
                hint=ZenithTier.at(tier.ordinal()+1).label()+"  ·  "+id+"  ·  "+parts.missingPos().toShortString();
            }
            send(player,new Panel(worldPosition,token,title,side,rows,message.isEmpty()?blocked:message,blocked.isEmpty(),
                    refundable?refund.resource():"",refundable?refund.units():0,
                    tier==null?ZenithTier.LUV:tier,remaining,isOwner,manifest,hint,request==null?null:request.token()));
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
            if (refund==null || HubReactorEscrow.pending(player) || !owner.equals(refund.owner()) || !refund.equals(HubReactorEscrow.refund(player))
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
                if (!session.tier.supports(line.requirement.minTier()))
                    return ZenithTier.upgradeHint(line.requirement.minTier());
                if (!seen.add(line.actual)) return "Один ресурс можно выбрать только один раз за рейс.";
                if (load.perFlight()>session.tier.capacity(line.actual)) return "Превышена вместимость секции.";
                if (load.amount()>line.left || load.perFlight()>line.stock) return "Проверь квоту и наличие груза.";
                parcels.add(new Parcel(line.requirement,line.actual,line.target,load.amount(),load.perFlight()));
            }
            return fly(player,core,new Authorization(player.getId(),session.grid,session.zenith),
                    new ZenithSeries(UUID.randomUUID(),session.tier,parcels),
                    request.automatic(),false);
        }

        // The schedule stores only unsent amounts. Authorizations are tied to the exact player
        // session, controller and AE grid, and must be granted again after any interruption.
        private void pause(String reason) {
            authorization=null;
            waiting=false;
            pauseReason=reason;
        }

        private void clearSeries() {
            pause("");
            series=null;
            setChanged();
        }

        private void checkAuthorization(ServerLevel world,ZenithMachine machine,ZenithTier tier,IGrid grid) {
            if (authorization==null) return;
            var player=world.getServer().getPlayerList().getPlayer(owner);
            if (player==null || player.getId()!=authorization.playerId || player.hasDisconnected()
                    || player.level()!=world || !player.isAlive() || player.isRemoved()
                    || player.gameMode.getGameModeForPlayer()!=GameType.SURVIVAL)
                pause("Владелец вышел или сменил режим.");
            else if (grid!=authorization.grid || machine!=authorization.machine || tier!=series.tier())
                pause("Проверь сеть и конструкцию.");
            else if (HubReactorEscrow.refund(player)!=null)
                pause("Остаток поставки нужно вернуть.");
        }

        private int allowance(HubReactor core,ServerPlayer player,HubReactorPlan plan,int side,Parcel parcel,HubReactorPlan.Author author) {
            if (parcel.target().equals(plan.site.id())) {
                int index=plan.rows.indexOf(parcel.requirement());
                if (index<0) return 0;
                var q=core.quota(player.getUUID(),author,index);
                int left=plan.acceptable(side,index);
                return q==null?left:Math.min(q.left(),left);
            }
            return core.expeditions.limitBulk(player,parcel.target(),parcel.requirement(),side,HubReactorRules.CAP);
        }

        private String resumeBlock(ServerPlayer player,HubReactor core,ZenithTier tier,IGrid grid) {
            if (!owner.equals(player.getUUID())) return "Серию может продолжить только владелец.";
            if (tier!=series.tier()) return "Для этой серии нужен «Зенит» "+series.tier().label()+".";
            if (grid==null) return "Проверь питание и канал МЭ-сети.";
            if (HubReactorEscrow.refund(player)!=null) return "Сначала верни остаток.";
            String denied=core.blocked(player);
            if (!denied.isEmpty()) return denied;
            var plan=core.progress();
            int side=plan.side(core.settings.node());
            if (!plan.site.gui() || side<0) return "Нет активного проекта.";
            String problem=series.weightProblem(plan);
            if (!problem.isEmpty()) return problem;
            var author=HubReactorTeams.capture(player);
            for (var parcel:series.parcels())
                if (allowance(core,player,plan,side,parcel,author)>0) return "";
            return "Квоты закрыты или проект изменился. Обновление в 00:00 МСК.";
        }

        private void continueOrder(ServerLevel world) {
            if (authorization==null) return;
            try {
                var machine=zenith();
                var tier=machine!=null && machine.hasAssembledFrame()?ZenithTier.at(machine.tierIndex()):null;
                inspectedTier=tier;
                checkAuthorization(world,machine,tier,node.isOnline()?node.getGrid():null);
                if (authorization==null) return;
                var player=world.getServer().getPlayerList().getPlayer(owner);
                var core=HubReactor.get(player.server);
                if (core==null || !supported(player)) {
                    pause("Сервис проектов недоступен.");
                    return;
                }
                if (flightTicks()>0 || core.cooling(owner) || HubReactorEscrow.pending(player) || !HubReactor.canUseInventory(player)) {
                    schedule(Math.max(20,flightTicks()));
                    return;
                }
                var denied=core.blocked(player);
                if (!denied.isEmpty()) {
                    pause(denied);
                    tell(player,"Зенит · Серия на паузе. "+denied);
                    return;
                }
                String result=fly(player,core,authorization,series,true,true);
                if (series==null) tell(player,"Зенит · "+result);
                else if (authorization==null) tell(player,"Зенит · Серия на паузе. "+result);
            } catch (RuntimeException | LinkageError failure) {
                pause("Ошибка отправки. Проверь груз.");
                report(failure);
            }
        }

        private void schedule(int delay) {
            level.scheduleTick(worldPosition,getBlockState().getBlock(),delay);
        }

        private String fly(ServerPlayer player,HubReactor core,Authorization access,ZenithSeries trip,
                           boolean automatic,boolean repeat) {
            // Both the quote and an automatic order can outlive a team change.
            var permit=ZenithLimit.access(player,access.machine,owner,true);
            if (!permit.allowed()) {
                if (repeat) pause(permit.reason());
                return permit.reason();
            }
            var plan=core.progress();
            if (plan==null || !plan.site.gui() || plan.side(core.settings.node())<0) {
                if (repeat) pause("Нет активного проекта.");
                return "Нет активного проекта.";
            }
            String problem=trip.weightProblem(plan);
            if (!problem.isEmpty()) {
                if (repeat) pause(problem);
                return problem;
            }
            int side=plan.side(core.settings.node());
            var source=IActionSource.ofPlayer(player,this);
            var grid=access.grid;
            var storage=grid.getStorageService().getInventory();
            var energy=grid.getEnergyService();
            var author=HubReactorTeams.capture(player);
            var transfers=new ArrayList<Transfer>();
            var budgeted=new ArrayList<Parcel>();
            for (var parcel:trip.parcels()) {
                int left=allowance(core,player,plan,side,parcel,author);
                if (left==0 && repeat) continue;
                if (left<parcel.left() && !repeat) return "Квота изменилась. Проверь количество.";
                var key=key(parcel.actual());
                if (key==null || key instanceof AEItemKey item && !HubReactorEscrow.matches(parcel.requirement(),parcel.actual(),item.toStack())) {
                    if (repeat) pause("Ресурс изменился.");
                    return "Ресурс изменился.";
                }
                int budget=Math.min(left,parcel.left());
                int n=Math.min(parcel.rate(),budget);
                long available=StorageHelper.poweredExtraction(energy,storage,key,n,source,Actionable.SIMULATE);
                if (available!=n) {
                    if (!repeat) return "Не хватает доступных ресурсов или энергии МЭ-сети.";
                    n=(int)Math.max(0,Math.min(available,n));
                }
                if (n>0) {
                    var op=new HubReactorPlan.Delivery(UUID.randomUUID(),parcel.target(),player.getUUID(),core.settings.node(),
                            parcel.actual(),n,author,parcel.requirement().ledgerKey(),parcel.requirement().tag(),true,
                            trip.tier().ordinal());
                    transfers.add(new Transfer(key,op));
                }
                if (automatic && budget>0) budgeted.add(parcel.remainder(budget,0));
            }
            if (transfers.isEmpty()) {
                if (budgeted.isEmpty()) {
                    clearSeries();
                    var stopped=ZenithDiagnostics.checkCargo(player,core,author,trip,null);
                    lastClosure=stopped==null?null:stopped.reason();
                    return "Квоты закрыты или проект изменился.";
                }
                if (!budgeted.equals(trip.parcels())) {
                    series=new ZenithSeries(trip.id(),trip.tier(),budgeted);
                    setChanged();
                }
                waiting=true;
                schedule(60);
                return "Ожидание груза.";
            }
            // Never replay an old budget after a failed or partial modulating call.
            if (repeat) {
                if (authorization!=access) return "Проверь сеть.";
                clearSeries();
            }
            var debited=new HashMap<String,Integer>();
            int loads=0;
            boolean partial=false;
            try {
                for (var transfer:transfers) {
                    var op=transfer.op;
                    if (!node.isOnline() || grid!=node.getGrid()) { partial=true;break; }
                    int taken=HubReactorEscrow.takeNetwork(player,op,owner,()->Math.toIntExact(
                            StorageHelper.poweredExtraction(energy,storage,transfer.key,op.amount(),source,Actionable.MODULATE)),loads==0);
                    if (taken>0) {
                        loads++;
                        if (automatic) debited.put(op.item(),taken);
                    }
                    if (taken!=op.amount()) { partial=true;break; }
                }
            } finally {
                if (loads>0) {
                    permit.launched(player.serverLevel(),trip.tier());
                    launch(trip.tier(),loads);
                    core.submit(player);
                }
            }
            if (loads==0) {
                if (repeat) {
                    series=trip;
                    pause("Сеть не выдала ресурс.");
                }
                return "Сеть не выдала ресурс.";
            }
            var next=ZenithSeries.outstanding(budgeted,debited);
            if (!next.isEmpty()) {
                series=new ZenithSeries(trip.id(),trip.tier(),next);
                if (partial) pause("Неполная загрузка. Проверь остаток.");
                else if (node.isOnline() && grid==node.getGrid()) {
                    authorization=access;
                    waiting=false;
                    schedule(trip.tier().ticks());
                } else pause("Проверь сеть.");
                setChanged();
            }
            if (partial) return "Груз принят частично. Проверь остатки.";
            return "На проверке · "+loads+" поз. · "+trip.tier().label();
        }

        private static void tell(ServerPlayer player,String text) { player.sendSystemMessage(Component.literal(text)); }
    }
}
