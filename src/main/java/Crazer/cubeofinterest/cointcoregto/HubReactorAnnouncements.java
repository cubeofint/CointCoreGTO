package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import static Crazer.cubeofinterest.cointcoregto.HubReactorNotice.Phase.*;

/** Server-side cues use vanilla packets. The client never decides when the world build is complete. */
final class HubReactorAnnouncements {
    private final HubReactorNotice.Audience audience = new HubReactorNotice.Audience();
    private HubReactorNotice current, published;
    private boolean publishing;
    private long retryAt;

    void receive(HubReactorNotice notice) { current = notice; }

    boolean coveringLaunch(HubReactorPlan plan) {
        return current != null && current.live(plan.run, System.currentTimeMillis())
                && (current.phase() == ASSEMBLED || current.phase() == IGNITION);
    }

    void tick(HubReactor owner) {
        if (owner.clock() % 10 != 0) return;
        var plan = owner.progress();
        boolean lobby = owner.installation != null;
        long now = lobby ? owner.shift.now() : System.currentTimeMillis();
        if (lobby) {
            current = owner.installation.notice(owner);
            publish(owner, now);
        }
        if (plan == null || current == null || !current.live(plan.run, now)) return;
        boolean late = current.phase() == ONLINE && current.expires() - now < HubReactorNotice.RESULT_MS - 15_000;
        for (var player : owner.server.getPlayerList().getPlayers()) {
            if (audience.first(player.getUUID(), current)) {
                player.sendSystemMessage(message(current, lobby, plan));
                if (!late) cue(player, current.phase(), lobby);
            }
            if (plan.phased() && audience.signal(player.getUUID(), current, now)) {
                player.sendSystemMessage(Component.literal("Обнаружен неизвестный сигнал.\nИсточник — за пределами Шва.")
                        .withStyle(ChatFormatting.GRAY)
                        .append(Component.literal("\nИдентификатор — HELIOS").withStyle(ChatFormatting.LIGHT_PURPLE)));
                player.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, .45f, .55f);
            }
        }
    }

    private void publish(HubReactor owner, long now) {
        if (publishing || owner.clock() < retryAt) return;
        var n = current;
        if (n == null && published == null) return;
        if (n != null && n.samePhase(published) && (n.phase() == ONLINE || published.expires() == n.expires()
                || published.expires() - now > HubReactorNotice.LIVE_MS / 2)) return;
        publishing = true;
        owner.async(() -> {
            owner.store.publish(n);
            return n;
        }, sent -> {
            published = sent;
            publishing = false;
        }, () -> {
            publishing = false;
            retryAt = owner.clock() + 60;
        });
    }

    static MutableComponent link(String label, String command) {
        return Component.literal("  [" + label + "]").withStyle(s -> s.withColor(ChatFormatting.GOLD)
                .withUnderlined(true).withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, command)));
    }

    static Component message(HubReactorNotice n, boolean lobby, HubReactorPlan plan) {
        boolean dawn = n.phase() == ONLINE && plan.phased();
        var text = Component.literal(dawn ? "ПРОЕКТ «АВРОРА» ЗАВЕРШЁН\n" : "Реактор  ")
                .withStyle(ChatFormatting.AQUA, ChatFormatting.BOLD);
        String note = switch (n.phase()) {
            case INVITE -> "В " + HubReactorShift.time(n.shift()) + " в хабе начнётся смена дронов.";
            case BUILDING -> "Дроны собирают корпус в хабе. Приходите посмотреть!";
            case FINAL -> "Normal и Expert собрали всё! Дроны устанавливают последние секции. Скоро запуск в хабе!";
            case ASSEMBLED -> "Корпус собран. Готовим запуск реактора в хабе.";
            case IGNITION -> "Строительство завершено! В хабе идёт запуск ядра.";
            case ONLINE -> dawn ? "Энергоснабжение станции восстановлено.\n"
                    + "Впервые за семнадцать циклов «Горизонт» снова сияет.\nСпасибо, инженеры.\n"
                    : "Ядро запущено! Спасибо всем, кто строил реактор на Normal и Expert.";
        };
        text.append(Component.literal(note).withStyle(s -> s.withColor(ChatFormatting.WHITE).withBold(false)));
        if (n.phase() == ONLINE) {
            text.append(link("Мировые проекты", "/project"));
            if (plan.reactorBuilt() && !plan.launching()) text.append(link("Повтор в меню", "/project watch"));
        } else {
            text.append(Component.literal("\nПлощадка в хабе · " + BlockPos.of(n.center()).toShortString())
                    .withStyle(s -> s.withColor(ChatFormatting.GRAY).withBold(false)));
            if (!lobby) text.append(link("Перейти в хаб", "/hub"));
            if (n.phase()==IGNITION && plan.showScheduled()) {
                text.append(Component.literal("\n" + HubReactorLaunch.credit(plan.launch.player(), plan.launch.side()))
                        .withStyle(s -> s.withColor(ChatFormatting.WHITE).withBold(false)));
                text.append(link("Смотреть в меню", "/project watch"));
            }
        }
        return text;
    }

    private static void cue(ServerPlayer player, HubReactorNotice.Phase phase, boolean lobby) {
        if (phase == ONLINE) {
            if (lobby) HubNetwork.deckPulse(player);
            player.connection.send(new ClientboundSetTitlesAnimationPacket(8, 48, 14));
            player.connection.send(new ClientboundSetSubtitleTextPacket(Component.literal("Normal  ×  Expert")
                    .withStyle(ChatFormatting.WHITE)));
            player.connection.send(new ClientboundSetTitleTextPacket(Component.literal("Реактор запущен!")
                    .withStyle(ChatFormatting.AQUA)));
            player.playNotifySound(SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6F, 1.0F);
        } else if (phase == INVITE || phase == FINAL || phase == IGNITION) {
            String label = switch (phase) {
                case INVITE -> "Скоро сборка реактора в хабе";
                case FINAL -> lobby ? "Последние секции реактора · Скоро запуск!"
                        : "Последние секции реактора · Успейте в хаб!";
                default -> "Реактор построен · Запуск ядра в хабе";
            };
            player.displayClientMessage(Component.literal(label).withStyle(ChatFormatting.AQUA), true);
            player.playNotifySound(SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.55F, 0.8F);
        }
    }
}
