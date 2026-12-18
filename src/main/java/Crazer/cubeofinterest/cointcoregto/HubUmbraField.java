package Crazer.cubeofinterest.cointcoregto;

import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeMod;
import static Crazer.cubeofinterest.cointcoregto.HubUmbraEvent.Kind.*;

/** Player-scoped effects. No changes to island blocks, other players' trials or saved attributes. */
final class HubUmbraField {
    private static final UUID GRAVITY=UUID.fromString("51302d24-8b2f-4f2b-84e8-776b854a2651");
    private HubUmbraEvent.Kind last=NONE;
    private boolean low,warned,completed;
    private int bank,second;

    private void gravity(ServerPlayer p,boolean value) {
        if(low==value)return;
        var g=p.getAttribute(ForgeMod.ENTITY_GRAVITY.get());
        if(g==null)return;
        g.removeModifier(GRAVITY);
        if(value)g.addTransientModifier(new AttributeModifier(GRAVITY,"Umbra storm",-.56,AttributeModifier.Operation.MULTIPLY_TOTAL));
        p.fallDistance=0;
        low=value;
    }
    void clear(ServerPlayer p) {
        gravity(p,false);
        if((last!=NONE || bank>0) && p.connection.connection.isConnected())
            HubResonanceNetwork.event(p,new HubUmbraEvent.View(NONE,0,0,0,0),null);
    }

    void tick(ServerPlayer p,HubUmbraEvent a,HubUmbraEvent.Pouch bag,long now,long tick,boolean mining) {
        var k=a.kind();
        if(k==NONE && last==NONE && bag.bank==0 && bank==0)return;
        int age=a.age(now);
        boolean warning=age<0;
        boolean change=last!=k || warning!=warned;
        int left=(k.duration-age+999)/1000;
        if(change && k!=NONE) {
            String title=warning?"Через "+((-age+999)/1000)+" с · "+k.title:k.title;
            p.sendSystemMessage(Component.literal("Горизонт  /  "+title).withStyle(net.minecraft.ChatFormatting.LIGHT_PURPLE));
            p.playNotifySound(warning?SoundEvents.NOTE_BLOCK_CHIME.value():k==EVAC?SoundEvents.BEACON_DEACTIVATE:
                    SoundEvents.BEACON_POWER_SELECT,SoundSource.PLAYERS,.8f,warning?1.4f:.74f);
        }
        if(a.done() && !completed)
            p.playNotifySound(SoundEvents.BEACON_ACTIVATE,SoundSource.PLAYERS,.7f,1.35f);
        if(k==EVAC && left!=second && (left==30 || left==10 || left<=5 && left>0))
            p.playNotifySound(SoundEvents.NOTE_BLOCK_BELL.value(),SoundSource.PLAYERS,.8f,1.5f-left*.025f);
        gravity(p,a.live(STORM,now));
        if(low)p.fallDistance=0;
        // A brief, bounded pull only on solid ground. Never pull someone out of an active phrase.
        if(a.live(COLLAPSE,now) && !a.done() && !mining && tick%8==0 && p.onGround() && !p.isShiftKeyDown()) {
            var direction=new Vec3(8.5-p.getX(),0,4.5-p.getZ());
            if(direction.lengthSqr()>4 && p.getDeltaMovement().horizontalDistanceSqr()<.09) {
                var d=direction.normalize();
                var foot=p.position().add(d.scale(1.2));
                if(!p.level().isEmptyBlock(net.minecraft.core.BlockPos.containing(foot.add(0,-1,0)))) {
                    p.push(d.x*.135,0,d.z*.135);
                    p.hurtMarked=true;
                }
            }
        }
        boolean pickup=!mining && a.pick(bag,now,p.getX(),p.getEyeY(),p.getZ());
        if(pickup) {
            p.playNotifySound(SoundEvents.AMETHYST_BLOCK_CHIME,SoundSource.PLAYERS,1f,1.6f);
            p.displayClientMessage(Component.literal("К следующей успешной серии  +"+bag.bank+"  ◆"),true);
        }
        if(change || bank!=bag.bank || completed!=a.done() || tick%5==0)
            HubResonanceNetwork.event(p,a.view(now,bag),null);
        bank=bag.bank;
        last=k;
        second=left;
        warned=warning;
        completed=a.done();
    }
}
