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
import net.minecraft.server.level.ServerPlayer;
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

/** Game nodes only. No inventory, passive export, chunk ticket or block tick. */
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

    public static int flightTicks(ZenithMachine machine) {
        var level=machine.getLevel();
        var port=machine.receiverPos();
        return level!=null && level.hasChunkAt(port) && level.getBlockEntity(port) instanceof Device device
                ? device.flightTicks() : 0;
    }

    private record Line(HubReactorMaterial requirement,String actual,UUID target,int left,long stock) {}
    private record Session(UUID token,long expires,IGrid grid,List<Line> lines,HubReactorEscrow.Refund refund,
                           ZenithMachine zenith) {}

    static final class Device extends BlockEntity implements IInWorldGridNodeHost, IActionHost {
        private UUID owner;
        private long flightEnd;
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
            return level==null ? 0 : (int)Math.max(0,Math.min(FLIGHT_TICKS,flightEnd-level.getGameTime()));
        }

        // This is a visual and launch cooldown only. The existing receipt is the sole source
        // of credit and refunds, even when the structure unloads or breaks during the ascent.
        private void launch() {
            flightEnd=level.getGameTime()+FLIGHT_TICKS;
            setChanged();
            level.sendBlockUpdated(worldPosition,getBlockState(),getBlockState(),Block.UPDATE_CLIENTS);
        }

        @Override public CompoundTag getUpdateTag() {
            var tag=new CompoundTag();
            tag.putLong("ZenithEnd",flightEnd);
            return tag;
        }
        @Override public void handleUpdateTag(CompoundTag tag) { flightEnd=tag.getLong("ZenithEnd"); }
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
            if (flightEnd>0) tag.putLong("ZenithEnd",flightEnd);
            node.saveToNBT(tag);
        }
        @Override public void load(CompoundTag tag) {
            super.load(tag);
            owner=tag.hasUUID("Owner")?tag.getUUID("Owner"):null;
            flightEnd=tag.getLong("ZenithEnd");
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
            var grid=node.getGrid();
            if (grid==null || !node.isOnline()) {
                sessions.remove(player.getUUID());
                tell(player,"Нет связи с МЭ-сетью. Проверь кабель, питание и свободный канал.");
                return;
            }
            long now=core.clock();
            var zenith=zenith();
            sessions.entrySet().removeIf(e->e.getValue().expires()<now);
            String message="";
            if (request!=null) {
                var session=sessions.get(player.getUUID());
                if (session==null || !session.token.equals(request.token())) {
                    tell(player,"Открой приёмник заново.");return;
                }
                sessions.remove(player.getUUID());
                if (session.grid!=grid) message="Сеть изменилась. Проверь остатки.";
                else if (request.index()>=0 && session.zenith!=zenith) message="Площадка изменилась. Проверь груз.";
                else if (request.index()>=0 && zenith!=null && !zenith.isFormed()) message="Зенит · Конструкция не собрана.";
                else if (request.index()>=0 && flightTicks()>0) message="Зенит · Дождись возвращения платформы.";
                else if (request.index()!=REFRESH) {
                    try {
                        message=transact(player,core,session,request);
                    } catch (RuntimeException | LinkageError error) {
                        org.apache.logging.log4j.LogManager.getLogger("CointCoreGTO:ProjectME")
                                .error("ME transaction failed at {}",worldPosition,error);
                        message="Ошибка поставки. Проверь состояние приёмника.";
                    }
                }
            }
            var plan=core.progress();
            var rows=new ArrayList<Row>();
            var lines=new ArrayList<Line>();
            int side=plan==null?-1:plan.side(core.settings.node());
            var refund=HubReactorEscrow.refund(player);
            String blocked=core.blocked(player);
            int remaining=flightTicks();
            if (remaining>0) blocked="Зенит · Рейс выполняется.";
            else if (zenith!=null && !zenith.isFormed()) blocked="Зенит · Конструкция не собрана.";
            if (refund!=null) blocked=owner.equals(refund.owner())?"Сначала верни остаток в МЭ-сеть.":"Остаток ждёт в приёмнике прежнего владельца.";
            String title="Нет активного проекта";
            if (plan!=null && plan.site.gui()) {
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
            UUID token=UUID.randomUUID();
            sessions.put(player.getUUID(),new Session(token,now+1200,grid,List.copyOf(lines),refund,zenith));
            send(player,new Panel(worldPosition,token,title,side,rows,message.isEmpty()?blocked:message,blocked.isEmpty(),
                    refund!=null && owner.equals(refund.owner())?refund.resource():"",refund==null?0:refund.units(),
                    zenith==null && remaining==0 ? -1 : remaining));
        }

        private String transact(ServerPlayer player,HubReactor core,Session session,Request request) {
            var source=IActionSource.ofPlayer(player,this);
            var grid=session.grid;
            var storage=grid.getStorageService().getInventory();
            var energy=grid.getEnergyService();
            if (request.index()==RETURN) {
                var refund=session.refund;
                if (refund==null || !owner.equals(refund.owner()) || !refund.equals(HubReactorEscrow.refund(player))
                        || !HubReactor.canUseInventory(player) || player.gameMode.getGameModeForPlayer()!=net.minecraft.world.level.GameType.SURVIVAL) return "Возврат сейчас недоступен.";
                var key=key(refund.resource());
                if (key==null) return "Неизвестный ресурс для возврата.";
                int restored=HubReactorEscrow.restore(player,refund,()->Math.toIntExact(
                        StorageHelper.poweredInsert(energy,storage,key,refund.units(),source,Actionable.MODULATE)));
                return restored==0?"Проверь свободное место и питание МЭ-сети.":"Возвращено в МЭ-сеть · "+restored;
            }
            var denied=core.blocked(player);
            if (!denied.isEmpty()) return denied;
            if (session.refund!=null || HubReactorEscrow.refund(player)!=null) return "Сначала верни остаток.";
            if (request.index()<0 || request.index()>=session.lines.size()) return "Проверь строку.";
            var l=session.lines.get(request.index());
            var plan=core.progress();
            int side=plan.side(core.settings.node());
            int n=request.amount();
            int index=plan.rows.indexOf(l.requirement);
            int left=l.target.equals(plan.site.id()) ?
                    (index>=0 ? plan.remaining(side,index) : 0) : core.expeditions.limitBulk(player,l.target,l.requirement,side,n);
            if (!plan.site.gui() || n<1 || n>left || n>l.left || n>l.stock) return "Квота изменилась. Проверь количество.";
            var key=key(l.actual);
            if (key==null || key instanceof AEItemKey item && !HubReactorEscrow.matches(l.requirement,l.actual,item.toStack()))
                return "Ресурс изменился.";
            var author=HubReactorTeams.capture(player);
            var op=new HubReactorPlan.Delivery(UUID.randomUUID(),l.target,player.getUUID(),core.settings.node(),
                    l.actual,n,author,l.requirement.id(),l.requirement.tag(),true);
            if (StorageHelper.poweredExtraction(energy,storage,key,n,source,Actionable.SIMULATE)!=n)
                return "Не хватает доступных ресурсов или энергии МЭ-сети.";
            int taken=HubReactorEscrow.takeNetwork(player,op,owner,()->Math.toIntExact(
                    StorageHelper.poweredExtraction(energy,storage,key,n,source,Actionable.MODULATE)));
            if (taken==0) return "Сеть не выдала ресурс.";
            core.submit(player);
            if (session.zenith!=null) launch();
            return "На проверке · "+taken+(l.requirement.liquid()?" мБ":" шт.");
        }
        private static void tell(ServerPlayer player,String text) { player.sendSystemMessage(Component.literal(text)); }
    }
}
