package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.HubReactorAdmin;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerAboutToStartEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;
import org.apache.logging.log4j.LogManager;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;

import static Crazer.cubeofinterest.cointcoregto.industry.StructureWand.say;

public final class StructureNetwork {
    private static final SimpleChannel NET=NetworkRegistry.newSimpleChannel(
            new ResourceLocation("cointcoregto","project_forms"),()->"1",PaletteNetwork::compatible,PaletteNetwork::compatible);
    private static final org.apache.logging.log4j.Logger LOG=LogManager.getLogger("CointCoreGTO:Forms");
    private static final Map<UUID,Integer> cooldown=new HashMap<>();
    private static Path file;
    private static byte[] library;
    private static boolean blocked;

    public static void install(IEventBus mod) {
        mod.addListener(StructureNetwork::setup);
        var bus=MinecraftForge.EVENT_BUS;
        bus.addListener(StructureNetwork::start);
        bus.addListener(StructureNetwork::stop);
        bus.addListener(StructureNetwork::login);
        bus.addListener(StructureNetwork::logout);
        bus.addListener(StructureNetwork::travel);
        bus.addListener(StructureWand::commands);
        bus.addListener(StructureWand::protect);
        bus.addListener(StructureWand::protectUse);
    }

    private static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(()->{
            NET.registerMessage(0,Action.class,Action::write,Action::read,(input,supplier)->{
                var ctx=supplier.get();
                var player=ctx.getSender();
                if (player!=null) ctx.enqueueWork(()->receive(player,input));
                ctx.setPacketHandled(true);
            },Optional.of(NetworkDirection.PLAY_TO_SERVER));
            NET.registerMessage(1,Update.class,Update::write,Update::read,(update,supplier)->{
                var ctx=supplier.get();
                ctx.enqueueWork(()->DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                        ()->()->StructureClient.receive(ctx.getNetworkManager(),update)));
                ctx.setPacketHandled(true);
            },Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        });
    }

    private static void start(ServerAboutToStartEvent event) {
        var server=event.getServer();
        file=(server.isDedicatedServer()?FMLPaths.CONFIGDIR.get():server.getWorldPath(LevelResource.ROOT).resolve("serverconfig"))
                .resolve("cointcoregto/project_forms.json");
        blocked=false;
        try {
            var book=StructureLibrary.read(file);
            library=StructureLibrary.encode(book);
            StructureForms.publish(book);
        } catch (IOException | RuntimeException bad) {
            blocked=true;
            StructureForms.publish(StructureLibrary.EMPTY);
            library=StructureLibrary.encode(StructureLibrary.EMPTY);
            LOG.error("Cannot load {}. Forms disabled to protect the file.",file,bad);
        }
    }

    private static void stop(ServerStoppedEvent event) {
        StructureForms.publish(StructureLibrary.EMPTY);
        StructureWand.stop();
        cooldown.clear();
        file=null;
        library=null;
    }

    private static boolean connected(ServerPlayer p) {
        return file!=null && p.connection!=null && !p.hasDisconnected()
                && p.server.getPlayerList().getPlayer(p.getUUID())==p && NET.isRemotePresent(p.connection.connection);
    }

    static boolean editor(ServerPlayer p) {
        if (!HubReactorAdmin.allowed(p)) return false;
        if (blocked || !connected(p)) {
            say(p,blocked ? "Проверь project_forms.json в журнале сервера." : "Обнови CointCoreGTO на клиенте.");
            return false;
        }
        return true;
    }

    private static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p && connected(p)) send(p,"sync","",library,null,null);
    }

    private static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) { StructureWand.forget(p);cooldown.remove(p.getUUID()); }
    }
    private static void travel(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) StructureWand.forget(p);
    }

    private static void send(ServerPlayer p,String kind,String token,byte[] data,BlockPos a,BlockPos b) {
        NET.send(PacketDistributor.PLAYER.with(()->p),new Update(kind,token,StructureForms.library().revision(),
                data,p.level().dimension().location().toString(),a,b));
    }
    static int library(ServerPlayer p) {
        if (!editor(p)) return 0;
        send(p,"library","",new byte[0],null,null);
        return 1;
    }
    static void bounds(ServerPlayer p,BlockPos a,BlockPos b) {
        if (connected(p)) send(p,"bounds","",new byte[0],a,b);
    }
    static void preview(ServerPlayer p,String token,StructureForm draft) {
        send(p,"draft",token,StructureLibrary.encode(draft),null,null);
    }

    private static void receive(ServerPlayer p,Action action) {
        if (!editor(p)) return;
        try {
            switch (action.op) {
                case "wand" -> StructureWand.give(p);
                case "library" -> library(p);
                case "clear" -> StructureWand.clear(p);
                case "first","second","cabin" -> {
                    if (action.pos==null || !StructureWand.isWand(p.getMainHandItem())
                            || !action.pos.closerToCenterThan(p.getEyePosition(),12)) return;
                    int tick=p.server.getTickCount();
                    if (cooldown.getOrDefault(p.getUUID(),-1)==tick) return;
                    cooldown.put(p.getUUID(),tick);
                    if (action.op.equals("cabin")) StructureWand.cabin(p,action.pos);
                    else StructureWand.point(p,action.pos,action.op.equals("first"));
                }
                case "give" -> {
                    if (!StructureForms.ids().contains(action.arg)) return;
                    ItemStack stack=StructureForms.stage(action.arg)>0 ?
                            new ItemStack(StructureScanner.block("cointcoregto:"+action.arg))
                            : StructureForms.definition(action.arg).asStack().copy();
                    if (!p.addItem(stack)) say(p,"Освободи ячейку инвентаря.");
                }
                case "apply" -> {
                    var form=StructureWand.pending(p,action.arg,action.value,action.revision);
                    change(p,action.revision,form.id(),form);
                    StructureWand.clear(p);
                }
                case "reset" -> {
                    if (!StructureForms.ids().contains(action.arg)) return;
                    change(p,action.revision,action.arg,null);
                }
            }
        } catch (IllegalArgumentException ex) { say(p,ex.getMessage()); }
        catch (IOException | RuntimeException ex) {
            LOG.error("Failed to process structure action {}",action.op,ex);
            say(p,"Не удалось обработать схему. Проверь журнал сервера.");
        }
    }

    private static void change(ServerPlayer p,long revision,String id,StructureForm form) throws IOException {
        var before=StructureForms.library();
        var next=before.change(revision,id,form);
        if (next==before) { say(p,"Схема уже применяется."); return; }
        var bytes=StructureLibrary.encode(next);
        var publish=StructureForms.prepare(next);
        next.write(file);
        publish.run();
        library=bytes;
        if (form==null && CustomWorks.ids().contains(id)) CustomWorks.deactivated(id);
        LOG.info("Player {} {} {} revision {}",p.getUUID(),form==null?"reset":"saved",id,next.revision());
        for (var player:p.server.getPlayerList().getPlayers()) if (connected(player)) send(player,"sync","",library,null,null);
        say(p,(form==null?"Сброс выполнен · ":"Форма сохранена · ")+StructureForms.title(id)+" · cointcoregto:"+id);
    }

    static void action(String op,String arg,String value,long revision) {
        NET.sendToServer(new Action(op,arg,value,revision,null));
    }
    static void point(boolean first,BlockPos pos) {
        NET.sendToServer(new Action(first?"first":"second","","",0,pos));
    }
    static void cabin(BlockPos pos) {
        NET.sendToServer(new Action("cabin","","",0,pos));
    }

    record Action(String op,String arg,String value,long revision,BlockPos pos) {
        void write(FriendlyByteBuf b) {
            b.writeUtf(op,12).writeUtf(arg,48).writeUtf(value,40).writeLong(revision);
            b.writeNullable(pos,FriendlyByteBuf::writeBlockPos);
        }
        static Action read(FriendlyByteBuf b) {
            return new Action(b.readUtf(12),b.readUtf(48),b.readUtf(40),b.readLong(),b.readNullable(FriendlyByteBuf::readBlockPos));
        }
    }

    record Update(String kind,String token,long revision,byte[] data,String dimension,BlockPos a,BlockPos b) {
        void write(FriendlyByteBuf buf) {
            buf.writeUtf(kind,12).writeUtf(token,40).writeLong(revision);
            buf.writeByteArray(data).writeUtf(dimension);
            buf.writeNullable(a,FriendlyByteBuf::writeBlockPos);
            buf.writeNullable(b,FriendlyByteBuf::writeBlockPos);
        }
        static Update read(FriendlyByteBuf b) {
            return new Update(b.readUtf(12),b.readUtf(40),b.readLong(),b.readByteArray(StructureLibrary.MAX_PACKET),
                    b.readUtf(),b.readNullable(FriendlyByteBuf::readBlockPos),b.readNullable(FriendlyByteBuf::readBlockPos));
        }
    }
}
