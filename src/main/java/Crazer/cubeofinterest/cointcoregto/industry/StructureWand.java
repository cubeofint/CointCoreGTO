package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.HubReactorAdmin;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.registries.ForgeRegistries;
import net.minecraft.resources.ResourceLocation;

import java.util.*;

public final class StructureWand extends Item {
    private static final Map<UUID,Selection> selections=new HashMap<>();
    private record Selection(String dimension,BlockPos a,BlockPos b,BlockPos cabin,String token,StructureForm draft,long revision) {}

    public StructureWand() { super(new Properties().stacksTo(1)); }

    static boolean isWand(ItemStack stack) { return stack.getItem() instanceof StructureWand; }
    @Override public Component getName(ItemStack stack) { return Component.literal("Конструктор мультиблоков").withStyle(ChatFormatting.AQUA); }
    @Override public boolean canAttackBlock(BlockState state,Level level,BlockPos pos,Player player) { return false; }
    @Override public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.literal("ЛКМ и ПКМ · выделить два угла").withStyle(ChatFormatting.GRAY));
        lines.add(Component.literal("СКМ до выделения · ось кабины «Зенита»").withStyle(ChatFormatting.GOLD));
        lines.add(Component.literal("Shift + ПКМ · библиотека и контроллеры").withStyle(ChatFormatting.AQUA));
        lines.add(Component.literal("Shift + ЛКМ · очистить выделение").withStyle(ChatFormatting.GRAY));
    }

    static void protect(PlayerInteractEvent.LeftClickBlock e) {
        if (isWand(e.getEntity().getMainHandItem())) e.setCanceled(true);
    }
    static void protectUse(PlayerInteractEvent.RightClickBlock e) {
        if (isWand(e.getEntity().getMainHandItem())) e.setCanceled(true);
    }

    static void commands(RegisterCommandsEvent event) {
        var root=Commands.literal("projectshape").requires(s->s.getEntity() instanceof ServerPlayer p && HubReactorAdmin.allowed(p))
                .executes(ctx->give(ctx.getSource().getPlayerOrException()))
                .then(Commands.literal("library").executes(ctx->StructureNetwork.library(ctx.getSource().getPlayerOrException())))
                .then(Commands.literal("cabin").executes(ctx->{
                    var p=ctx.getSource().getPlayerOrException();
                    return cabin(p,p.blockPosition().below());
                }))
                .then(Commands.literal("clear").executes(ctx->{clear(ctx.getSource().getPlayerOrException());return 1;}));
        for (boolean first:new boolean[]{true,false})
            root.then(Commands.literal(first?"pos1":"pos2").executes(ctx->{
                var p=ctx.getSource().getPlayerOrException(); point(p,p.blockPosition(),first); return 1;
            }));
        event.getDispatcher().register(root);
    }

    static int give(ServerPlayer p) {
        if (!StructureNetwork.editor(p)) return 0;
        var item=ForgeRegistries.ITEMS.getValue(new ResourceLocation("cointcoregto","structure_wand"));
        if (!(item instanceof StructureWand)) return 0;
        if (!p.getInventory().contains(new ItemStack(item)) && !p.addItem(new ItemStack(item))) {
            say(p,"Освободи одну ячейку инвентаря.");return 0;
        }
        say(p,"Конструктор · ЛКМ и ПКМ по углам. Shift + ПКМ — библиотека, Shift + ЛКМ — очистить.");
        return 1;
    }

    static void say(ServerPlayer player,String text) { player.sendSystemMessage(Component.literal(text)); }
    static void clear(ServerPlayer player) {
        forget(player);
        StructureNetwork.bounds(player,null,null);
        player.displayClientMessage(Component.literal("Выделение снято"),true);
    }
    static void forget(ServerPlayer p) { selections.remove(p.getUUID()); }
    static void stop() { selections.clear(); }

    static int cabin(ServerPlayer p,BlockPos deck) {
        if (!StructureNetwork.editor(p)) return 0;
        var level=p.serverLevel();
        if (!level.isInWorldBounds(deck) || !level.hasChunkAt(deck)) return 0;
        selections.put(p.getUUID(),new Selection(level.dimension().location().toString(),null,null,deck.immutable(),"",null,0));
        StructureNetwork.bounds(p,null,null);
        say(p,"Ось кабины · "+deck.toShortString()+" · Теперь выдели основание «Зенита». Shift + ЛКМ для сброса.");
        return 1;
    }

    public static void point(ServerPlayer p,BlockPos pos,boolean first) {
        if (!StructureNetwork.editor(p) || !pos.closerToCenterThan(p.position(),160)) return;
        var level=p.serverLevel();
        var dimension=level.dimension().location().toString();
        var old=selections.get(p.getUUID());
        if (old!=null && !old.dimension.equals(dimension)) old=null;
        BlockPos a=first?pos.immutable():old==null?null:old.a;
        BlockPos b=!first?pos.immutable():(old==null || old.a!=null ? null : old.b);
        BlockPos cabin=old==null ? null : old.cabin;
        selections.put(p.getUUID(),new Selection(dimension,a,b,cabin,"",null,0));
        StructureNetwork.bounds(p,a,b);
        p.displayClientMessage(Component.literal((first?"Угол 1 · ":"Угол 2 · ")+pos.toShortString()),true);
        if (a==null || b==null) return;
        try {
            var form=StructureScanner.capture(level,a,b,cabin);
            var token=UUID.randomUUID().toString();
            long revision=StructureForms.library().revision();
            selections.put(p.getUUID(),new Selection(dimension,a,b,cabin,token,form,revision));
            StructureNetwork.preview(p,token,form);
        } catch (IllegalArgumentException ex) { say(p,ex.getMessage()); }
    }

    static StructureForm pending(ServerPlayer p,String token,String name,long revision) {
        var s=selections.get(p.getUUID());
        if (s==null || s.draft==null || !s.token.equals(token) || revision!=s.revision
                || !p.level().dimension().location().toString().equals(s.dimension))
            throw new IllegalArgumentException("Чертёж устарел. Повтори выделение.");
        var actual=StructureScanner.capture(p.serverLevel(),s.a,s.b,s.cabin);
        if (!actual.equals(s.draft)) throw new IllegalArgumentException("Постройка изменилась. Выдели её заново.");
        return CustomWorks.ids().contains(actual.id()) ? actual.named(name) : actual;
    }
}
