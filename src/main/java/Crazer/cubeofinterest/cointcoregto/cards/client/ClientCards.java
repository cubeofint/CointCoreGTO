package Crazer.cubeofinterest.cointcoregto.cards.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.cards.CardTableRegistry;
import Crazer.cubeofinterest.cointcoregto.cards.PacketCardState;
import Crazer.cubeofinterest.cointcoregto.cards.PacketTableState;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientCards {
    static PacketCardState state;
    static long receivedAt;

    private ClientCards() {}

    @Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ModEvents {
        private ModEvents() {}

        @SubscribeEvent
        public static void registerRenderer(EntityRenderersEvent.RegisterRenderers event) {
            event.registerBlockEntityRenderer(CardTableRegistry.TABLE_ENTITY.get(), RenderCardTable::new);
        }
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        state = null;
        receivedAt = 0;
    }

    static Connection connection() {
        var listener = Minecraft.getInstance().getConnection();
        return listener == null ? null : listener.getConnection();
    }

    private static void error(Minecraft client, String key) {
        if (!key.isEmpty() && client.player != null)
            client.player.displayClientMessage(Component.translatable(key).withStyle(ChatFormatting.RED), false);
    }

    public static void receive(Connection connection, PacketCardState message) {
        if (connection != connection() || !connection.isConnected()) return;
        Minecraft client = Minecraft.getInstance();
        error(client, message.error);
        if (message.phase == PacketCardState.PHASE_NONE) {
            state = null;
            if (client.screen instanceof GuiCardTable) client.setScreen(null);
            return;
        }

        PacketCardState previous = state;
        boolean sameGame = previous != null && previous.session == message.session;
        state = message;
        receivedAt = System.currentTimeMillis();
        boolean turnBegins = myTurn(message) && (!sameGame || !myTurn(previous));
        if (sameGame && client.screen instanceof GuiCardTable screen) {
            screen.update(message);
            if (turnBegins) screen.cueYourTurn();
        } else if (message.open) {
            client.setScreen(new GuiCardTable(message));
        } else if (sameGame) {
            int fresh = Math.min(message.logSeq - previous.logSeq, message.log.size());
            for (int i = message.log.size() - fresh; i < message.log.size(); i++) {
                switch (message.log.get(i).kind) {
                    case 7 -> sound("random.levelup", 1F);
                    case 8, 10 -> sound("note.pling", 2F);
                    case 9 -> sound("note.bass", 0.6F);
                    default -> {}
                }
            }
            if (turnBegins) sound("note.pling", 1.2F);
        }
    }

    public static void receive(Connection connection, PacketTableState message) {
        if (connection != connection() || !connection.isConnected()) return;
        Minecraft client = Minecraft.getInstance();
        error(client, message.error);
        if (message.closed) {
            if (client.screen instanceof GuiTableGames) client.setScreen(null);
        } else if (message.open) {
            client.setScreen(new GuiTableGames(message));
        } else if (client.screen instanceof GuiTableGames screen) {
            screen.update(message);
        }
    }

    private static boolean myTurn(PacketCardState state) {
        return state.phase == PacketCardState.PHASE_PLAYING && state.you >= 0 && state.turn == state.you;
    }

    static void sound(String name, float pitch) {
        String path = switch (name) {
            case "random.levelup" -> "entity.player.levelup";
            case "note.pling" -> "block.note_block.pling";
            case "note.bass" -> "block.note_block.bass";
            case "random.pop" -> "entity.item.pickup";
            case "dig.cloth" -> "block.wool.hit";
            case "mob.bat.takeoff" -> "entity.bat.takeoff";
            default -> throw new IllegalArgumentException("Unknown card sound " + name);
        };
        SoundEvent sound = SoundEvent.createVariableRangeEvent(ResourceLocation.tryParse("minecraft:" + path));
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(sound, pitch));
    }
}
