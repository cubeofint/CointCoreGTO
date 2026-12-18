package Crazer.cubeofinterest.cointcoregto.industry;

import net.minecraft.client.Minecraft;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.apache.logging.log4j.LogManager;

@Mod.EventBusSubscriber(modid="cointcoregto",value=Dist.CLIENT)
public final class StructureClient {
    private static StructureLibrary last=StructureLibrary.EMPTY;
    private static long lastRight;

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void interact(InputEvent.InteractionKeyMappingTriggered event) {
        var mc=Minecraft.getInstance();
        if (mc.player==null || !StructureWand.isWand(mc.player.getMainHandItem()) ||
                (!event.isAttack() && !event.isUseItem() && !event.isPickBlock())) return;
        event.setCanceled(true);
        event.setSwingHand(false);
        if (event.getHand()!=InteractionHand.MAIN_HAND) return;
        if (event.isPickBlock()) {
            if (mc.hitResult instanceof BlockHitResult hit && hit.getType()==HitResult.Type.BLOCK)
                StructureNetwork.cabin(hit.getBlockPos());
            else mc.player.displayClientMessage(Component.literal("Укажи блок под кабиной «Зенита»"),true);
            return;
        }
        if (event.isUseItem()) {
            long now=net.minecraft.Util.getMillis();
            if (now-lastRight<320) return;
            lastRight=now;
        }
        if (mc.player.isShiftKeyDown()) StructureNetwork.action(event.isAttack()?"clear":"library","","",0);
        else if (mc.hitResult instanceof BlockHitResult h && h.getType()==HitResult.Type.BLOCK)
            StructureNetwork.point(event.isAttack(),h.getBlockPos());
        else mc.player.displayClientMessage(Component.literal("Выбери угол на блоке или используй /projectshape pos1 и pos2"),true);
    }

    static void receive(Connection connection,StructureNetwork.Update update) {
        var mc=Minecraft.getInstance();
        if (mc.getConnection()==null || mc.getConnection().getConnection()!=connection || !connection.isConnected()) return;
        try {
            switch (update.kind()) {
                case "bounds" -> StructureSelectionRenderer.update(update.dimension(),update.a(),update.b());
                case "sync" -> sync(StructureLibrary.decode(update.data(),StructureLibrary.class));
                case "history","version" -> {
                    if (mc.screen instanceof StructureArchiveScreen screen) screen.receive(update);
                }
                case "draft","library" -> mc.setScreen(new StructureScreen(update.kind().equals("draft") ?
                        StructureLibrary.decode(update.data(),StructureForm.class) : null,update.revision(),update.token()));
            }
        } catch (RuntimeException error) {
            LogManager.getLogger("CointCoreGTO:Forms").error("Could not display machine designs",error);
            if (mc.player!=null) mc.player.sendSystemMessage(Component.literal("Не удалось открыть схемы. Сверь версии сборки."));
        }
    }

    private static void sync(StructureLibrary next) {
        var changes=StructureForms.changed(last,next);
        if (!Minecraft.getInstance().hasSingleplayerServer()) StructureForms.publish(next);
        last=next;
        if (changes.contains(PaletteCatalog.ZENITH)) ZenithProjection.refreshMaterials();
        PaletteClientCache.refresh(changes);
    }

    @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        if (!Minecraft.getInstance().hasSingleplayerServer()) sync(StructureLibrary.EMPTY);
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void integratedStopped(ServerStoppedEvent event) {
        Minecraft.getInstance().execute(()->sync(StructureLibrary.EMPTY));
    }
}
