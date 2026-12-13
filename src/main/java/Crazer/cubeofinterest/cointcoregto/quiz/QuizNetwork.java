package Crazer.cubeofinterest.cointcoregto.quiz;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.quiz.client.QuizScreen;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
public final class QuizNetwork {
    public static final int QUIT = -2;
    private static final String VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            ResourceLocation.fromNamespaceAndPath(CointCoreGTO.MODID, "quiz"), () -> VERSION,
            QuizNetwork::compatible, QuizNetwork::compatible);

    private QuizNetwork() {}

    private static boolean compatible(String version) {
        return VERSION.equals(version) || NetworkRegistry.ABSENT.equals(version);
    }

    @SubscribeEvent
    public static void setup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            CHANNEL.registerMessage(0, Question.class, Question::encode, Question::decode, Question::handle,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(1, Result.class, Result::encode, Result::decode, Result::handle,
                    Optional.of(NetworkDirection.PLAY_TO_CLIENT));
            CHANNEL.registerMessage(2, Answer.class, Answer::encode, Answer::decode, Answer::handle,
                    Optional.of(NetworkDirection.PLAY_TO_SERVER));
        });
    }

    static boolean supports(ServerPlayer player) {
        return player.connection != null && player.connection.connection.isConnected()
                && CHANNEL.isRemotePresent(player.connection.connection);
    }

    static void question(ServerPlayer player, QuizRound round) {
        var card = round.card();
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new Question(round.id, round.number(), QuizRound.COUNT, (int) QuizRound.QUESTION_MS,
                        card.category(), card.text(), card.answers()));
    }

    static void feedback(ServerPlayer player, QuizRound round, int chosen) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new Result(round.id, round.number(), chosen, round.card().correct(), round.score(), false));
    }

    static void finish(ServerPlayer player, QuizRound round) {
        CHANNEL.send(PacketDistributor.PLAYER.with(() -> player),
                new Result(round.id, QuizRound.COUNT, -1, -1, round.score(), true));
    }

    public static void answer(Question question, int choice) {
        CHANNEL.sendToServer(new Answer(question.id, question.number, choice));
    }

    public record Question(UUID id, int number, int total, int durationMs, String category, String text, List<String> options) {
        void encode(FriendlyByteBuf buffer) {
            buffer.writeUUID(id);
            buffer.writeByte(number);
            buffer.writeByte(total);
            buffer.writeVarInt(durationMs);
            buffer.writeUtf(category, 32);
            buffer.writeUtf(text, QuizBank.QUESTION_LIMIT);
            for (String option : options) buffer.writeUtf(option, QuizBank.ANSWER_LIMIT);
        }

        static Question decode(FriendlyByteBuf buffer) {
            UUID id = buffer.readUUID();
            int number = buffer.readUnsignedByte(), total = buffer.readUnsignedByte(), duration = buffer.readVarInt();
            String category = buffer.readUtf(32), text = buffer.readUtf(QuizBank.QUESTION_LIMIT);
            List<String> options = new ArrayList<>(4);
            for (int i = 0; i < 4; i++) options.add(buffer.readUtf(QuizBank.ANSWER_LIMIT));
            return new Question(id, number, total, duration, category, text, List.copyOf(options));
        }

        static void handle(Question question, Supplier<NetworkEvent.Context> supplier) {
            var ctx = supplier.get();
            Connection connection = ctx.getNetworkManager();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> QuizScreen.receive(connection, question)));
            ctx.setPacketHandled(true);
        }
    }

    public record Result(UUID id, int number, int chosen, int correct, int score, boolean finished) {
        void encode(FriendlyByteBuf buffer) {
            buffer.writeUUID(id);
            buffer.writeByte(number);
            buffer.writeByte(chosen);
            buffer.writeByte(correct);
            buffer.writeByte(score);
            buffer.writeBoolean(finished);
        }

        static Result decode(FriendlyByteBuf buffer) {
            return new Result(buffer.readUUID(), buffer.readUnsignedByte(), buffer.readByte(), buffer.readByte(),
                    buffer.readUnsignedByte(), buffer.readBoolean());
        }

        static void handle(Result result, Supplier<NetworkEvent.Context> supplier) {
            var ctx = supplier.get();
            Connection connection = ctx.getNetworkManager();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT,
                    () -> () -> QuizScreen.receive(connection, result)));
            ctx.setPacketHandled(true);
        }
    }

    record Answer(UUID id, int number, int choice) {
        void encode(FriendlyByteBuf buffer) {
            buffer.writeUUID(id);
            buffer.writeByte(number);
            buffer.writeByte(choice);
        }

        static Answer decode(FriendlyByteBuf buffer) {
            return new Answer(buffer.readUUID(), buffer.readUnsignedByte(), buffer.readByte());
        }

        static void handle(Answer answer, Supplier<NetworkEvent.Context> supplier) {
            var ctx = supplier.get();
            ctx.enqueueWork(() -> {
                ServerPlayer player = ctx.getSender();
                if (player != null) QuizService.answer(player, answer.id, answer.number, answer.choice);
            });
            ctx.setPacketHandled(true);
        }
    }
}
