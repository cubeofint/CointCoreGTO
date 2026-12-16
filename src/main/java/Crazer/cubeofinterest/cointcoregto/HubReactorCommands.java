package Crazer.cubeofinterest.cointcoregto;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.LongArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;


@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class HubReactorCommands {
    private HubReactorCommands() {}

    private static int replay(CommandContext<CommandSourceStack> ctx,long start) throws CommandSyntaxException {
        var source=ctx.getSource();
        var core=HubReactor.get(source.getServer());
        if (core==null || !core.fresh()) return reply(source,"Ждём ответ общей базы.");
        if (core.progress()==null || !core.progress().site.gui()) return reply(source,"Сезон пока не открыт.");
        if (core.views.openReplay(source.getPlayerOrException(),core,start)) return 1;
        return reply(source,"Для просмотра истории обнови клиент GTO.");
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        HubResonance.register(event);
        var root = Commands.literal("project")
                .requires(s -> HubReactor.get(s.getServer()) != null)
                .executes(ctx -> {
                    var source = ctx.getSource();
                    var reactor = HubReactor.get(source.getServer());
                    if (reactor != null && source.getEntity() instanceof ServerPlayer player
                            && reactor.views.open(player, reactor)) return 1;
                    return status(source);
                })
                .then(Commands.literal("status").executes(ctx -> status(ctx.getSource())))
                .then(Commands.literal("replay").requires(s -> s.getEntity() instanceof ServerPlayer)
                        .executes(ctx -> replay(ctx,0))
                        .then(Commands.literal("season").executes(ctx -> replay(ctx,Long.MAX_VALUE)))
                        .then(Commands.argument("shift",LongArgumentType.longArg(1,Long.MAX_VALUE-1))
                                .executes(ctx -> replay(ctx,LongArgumentType.getLong(ctx,"shift")))))
                .then(Commands.literal("architect").requires(HubReactorCommands::admin)
                        .executes(ctx -> HubReactorArchitect.open(ctx.getSource().getPlayerOrException(),true)))
                .then(Commands.literal("blueprints").requires(HubReactorCommands::admin)
                        .executes(ctx -> HubReactorArchitect.open(ctx.getSource().getPlayerOrException(),false)))
                .then(Commands.literal("admin").requires(s -> s.getEntity() instanceof ServerPlayer player
                                && HubReactorAdmin.allowed(player))
                        .executes(ctx -> {
                            var service=HubReactor.get(ctx.getSource().getServer());
                            return service==null ? 0 : service.admin.open(service,ctx.getSource().getPlayerOrException());
                        }))
                .then(Commands.literal("energy").executes(ctx -> {
                    var source = ctx.getSource();
                    var service = HubReactor.get(source.getServer());
                    if (service == null) return 0;
                    if (source.getEntity() instanceof ServerPlayer player && service.views.energy(player,service)) return 1;
                    return reply(source,service.grid.status());
                }))
                .then(Commands.literal("watch").requires(s -> s.getEntity() instanceof ServerPlayer).executes(ctx -> {
                    var source = ctx.getSource();
                    var service = HubReactor.get(source.getServer());
                    if (service == null || !service.fresh()) return reply(source, "Ждём ответ общей базы.");
                    if (service.progress() == null || !service.progress().reactorBuilt())
                        return reply(source, "Запуск откроется после завершения сбора на Normal и Expert.");
                    if (service.progress().waitingForSite())
                        return reply(source, "Материалы собраны. Трансляция откроется, когда хаб подтвердит готовность реактора.");
                    if (service.views.watch(source.getPlayerOrException(), service)) return 1;
                    return reply(source, "Для просмотра запуска обнови клиент GTO.");
                }))
                .then(Commands.literal("give").requires(s -> s.getEntity() instanceof ServerPlayer
                                && !HubService.isLobby(s.getServer()))
                        .executes(ctx -> give(ctx, 0))
                        .then(Commands.argument("amount", IntegerArgumentType.integer(1, 64))
                                .executes(ctx -> give(ctx, IntegerArgumentType.getInteger(ctx, "amount")))))
                .then(Commands.literal("check").requires(HubReactorCommands::admin)
                        .then(Commands.argument("center", BlockPosArgument.blockPos()).executes(ctx -> {
                            if (!admin(ctx.getSource())) return 0;
                            var position = BlockPosArgument.getBlockPos(ctx, "center");
                            String issue = HubReactorSite.check(ctx.getSource().getLevel(), position);
                            return reply(ctx.getSource(), issue != null ? issue :
                                    "Свободно · от " + position.offset(-6, 0, -6).toShortString()
                                            + " до " + position.offset(6, 14, 6).toShortString());
                        })));
        if (HubReactorExpedition.enabled()) {
            root.then(Commands.literal("expedition").executes(ctx -> {
                var source = ctx.getSource();
                var service = HubReactor.get(source.getServer());
                if (service == null) return 0;
                if (source.getEntity() instanceof ServerPlayer player && service.views.expedition(player,service)) return 1;
                return reply(source,service.expeditions.status());
            }));
        }
        var start = Commands.literal("start").requires(HubReactorCommands::admin);
        var gui = Commands.literal("gui");
        for (String size : new String[]{"demo", "full"}) {
            gui.then(Commands.literal(size).executes(ctx -> {
                var source = ctx.getSource();
                if (!admin(source)) return 0;
                HubReactor.get(source.getServer()).startGui(size.equals("demo"), text -> reply(source, text));
                return 1;
            }));
            start.then(Commands.literal(size).then(Commands.argument("center", BlockPosArgument.blockPos())
                    .executes(ctx -> {
                        var source = ctx.getSource();
                        if (!admin(source)) return 0;
                        HubReactor.get(source.getServer()).create(BlockPosArgument.getBlockPos(ctx, "center"),
                                size.equals("demo"), text -> reply(source, text));
                        return 1;
                    })));
        }
        root.then(start.then(gui));
        var next = Commands.literal("next").requires(HubReactorCommands::admin);
        for (HubReactorChain stage : HubReactorChain.ALL) {
            if (stage == HubReactorChain.REACTOR) continue;
            next.then(Commands.literal(stage.key).executes(ctx -> {
                var source = ctx.getSource();
                if (!admin(source)) return 0;
                HubReactor.get(source.getServer()).advance(stage, text -> reply(source, text));
                return 1;
            }));
        }
        if (!HubReactorChain.reactorOnly()) root.then(next);
        root.then(Commands.literal("dismantle").requires(HubReactorCommands::admin)
                .then(Commands.argument("center", BlockPosArgument.blockPos()).executes(ctx -> {
                    var source = ctx.getSource();
                    if (!admin(source)) return 0;
                    var reactor = HubReactor.get(source.getServer());
                    var center = BlockPosArgument.getBlockPos(ctx, "center");
                    String issue = reactor.dismantle(center);
                    if (issue != null) {
                        source.sendFailure(Component.literal(issue));
                        return 0;
                    }
                    return reply(source, "Демо разобрано на " + center.toShortString()
                            + ". Поставки сохранены. Проект остаётся на паузе.");
                })));
        for (String action : new String[]{"pause", "resume"}) {
            root.then(Commands.literal(action).requires(HubReactorCommands::admin).executes(ctx -> {
                var source = ctx.getSource();
                if (!admin(source)) return 0;
                HubReactor.get(source.getServer()).pause(action.equals("pause"), text -> reply(source, text));
                return 1;
            }));
        }
        var dock = Commands.literal("dock").requires(HubReactorCommands::admin)
                .executes(ctx -> dock(ctx.getSource(), "status"));
        for (String action : new String[]{"status","set","auto","off","preview"})
            dock.then(Commands.literal(action).executes(ctx -> dock(ctx.getSource(), action)));
        event.getDispatcher().register(root.then(dock));
    }

    private static int dock(CommandSourceStack source,String action) {
        var service=HubReactor.get(source.getServer());
        if (!admin(source) || service==null || service.freight==null) return 0;
        return reply(source,service.freight.control(service,source,action));
    }

    static boolean admin(CommandSourceStack source) {
        return source.hasPermission(3) && HubReactor.get(source.getServer()) != null
                && HubService.isLobby(source.getServer()) && source.getLevel().dimension() == Level.OVERWORLD;
    }

    private static int reply(CommandSourceStack source, String text) {
        source.sendSuccess(() -> Component.literal(text), false);
        return 1;
    }

    private static String meter(int basisPoints, String color) {
        int filled = basisPoints / 1000;
        return color + "|".repeat(filled) + "§8" + "|".repeat(10 - filled) + color + " " + basisPoints / 100 + "%";
    }

    private static int give(CommandContext<CommandSourceStack> ctx, int amount) throws CommandSyntaxException {
        var source = ctx.getSource();
        var reactor = HubReactor.get(source.getServer());
        return reactor == null ? 0 : reply(source, reactor.give(source.getPlayerOrException(), amount));
    }

    private static int status(CommandSourceStack source) {
        var reactor = HubReactor.get(source.getServer());
        if (reactor == null) return 0;
        if (reactor.installation != null && !reactor.installation.status().isEmpty())
            reply(source, "Площадка реактора · " + reactor.installation.status());
        if (!reactor.fresh()) return reply(source, "Мировые проекты · Ожидание ответа общей базы.");
        var plan = reactor.progress();
        if (plan == null) {
            if (admin(source)) reply(source, "/project start gui demo|full");
            return reply(source, "Реактор · Стройка ещё не началась.");
        }
        var site = plan.site;
        if (reactor.installation != null && !site.demo())
            reply(source, "Дроны · " + reactor.shift.status() + " · каждые 6 часов на 5 минут");
        String title=plan.phased() ? "Реактор «Аврора»" : plan.project.title;
        if (plan.phased() && !plan.complete())
            title+=" · Этап "+(plan.phase()+1)+"/9 · "+HubReactorPhase.ALL.get(plan.phase()).label();
        reply(source, "§b" + title + " §7· §f" + (site.demo() ? "Демо" : "Полный") + " · собрано " + plan.overall() / 100
                + "%" + (site.paused() ? " §c· Пауза" : ""));
        reply(source, "§bNormal " + meter(plan.progress(0), "§b") + "  §6Expert " + meter(plan.progress(1), "§6"));
        for (int i=0;i<plan.rows.size();i++) {
            var mat=plan.rows.get(i);
            if (mat.resonance() && i==plan.resonanceIndex())
                reply(source, "§dКристаллы Умбры · хаб · "+plan.total(0,i)+"/"+mat.normal()+" · /resonance");
            if (plan.phased() && !plan.open(i)) continue;
            String tier=mat.minTier()<0?"":" §7[Зенит "+HubReactorPhase.ALL.get(mat.minTier()).tier+"]";
            reply(source, mat.label()+tier+"  §b"+plan.total(0,i)+"/"+mat.normal()+"  §6"+plan.total(1,i)+"/"+mat.expert());
        }
        if (plan.reactorBuilt()) {
            if (plan.waitingForSite())
                return reply(source, site.paused() ? "Сборка реактора на паузе." :
                        "Материалы собраны. Ждём готовности реактора в хабе. Голосование откроется после запуска.");
            if (plan.launching())
                return reply(source, "Трансляция в меню · " + HubReactorLaunch.status(plan.launch.position()) + " · /project watch");
            reply(source, "Повтор запуска реактора · /project watch");
            reply(source, reactor.grid.status() + " · /project energy");
            if (HubReactorExpedition.enabled() && plan.gateBuilt())
                reply(source,reactor.expeditions.status()+" · /project expedition");
        }
        if (reactor.builder != null) {
            if (site.gui()) {
                if (site.paused()) return reply(source, "Сбор приостановлен.");
                if (!plan.complete()) return reply(source, "Поставки принимают Normal и Expert.");
                if (HubReactorChain.reactorOnly()) return reply(source, "Все материалы собраны.");
                var next = plan.project.next();
                if (next == null) return reply(source, "Все мировые проекты завершены.");
                return reply(source, "Следующий проект · " + next.title + (admin(source) ? " · /project next " + next.key : ""));
            }
            if (site.demo() && site.paused() && admin(source)) reply(source, "/project start gui demo|full");
            return reply(source, "Центр · " + site.x() + " " + site.y() + " " + site.z()
                    + (site.paused() ? "" : " · " + reactor.builder.status()));
        }
        if (source.getEntity() instanceof ServerPlayer p && HubReactorEscrow.pending(p))
            return reply(source, "Ждём подтверждения поставки. Для возврата оставь свободную ячейку.");
        if (!site.paused() && !plan.complete()) {
            if (plan.progress(plan.side(reactor.settings.node())) == 10000)
                return reply(source, "Все материалы этой ноды собраны. Ждём вторую половину.");
            reply(source, "/project give [число] · Сдать из основной руки. Без числа — до одной стопки.");
        }
        return 1;
    }
}
