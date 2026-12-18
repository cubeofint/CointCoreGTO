package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubEchoClock;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.HubOrbitLift;
import Crazer.cubeofinterest.cointcoregto.HubRailLine;
import Crazer.cubeofinterest.cointcoregto.HubRailCabin;
import Crazer.cubeofinterest.cointcoregto.HubStationSystems;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID,value=Dist.CLIENT)
public final class ClientHubTransit extends ClientHubTransitArt {
    private static ClientHubTransit art;
    private static final ResourceLocation DRONE=ResourceLocation.tryParse("cointcoregto:textures/horizon/maintenance.png");
    private final BufferBuilder hull=new BufferBuilder(524288), glass=new BufferBuilder(131072);
    private final BufferBuilder plating=new BufferBuilder(131072);
    private final MultiBufferSource.BufferSource text=MultiBufferSource.immediate(new BufferBuilder(16384));
    private final Matrix4f view=new Matrix4f();
    private final Quaternionf rotation=new Quaternionf();
    private Frustum frustum;

    private ClientHubTransit() {}

    @SubscribeEvent public static void board(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getLevel().isClientSide || !HubOrbitLift.station(event.getLevel())
                || event.getHand()!=InteractionHand.MAIN_HAND || event.getPos().getY()!=HubRailLine.DECK-1) return;
        var mc=Minecraft.getInstance();
        var p=mc.player;
        if (p==null || event.getEntity()!=p || mc.screen!=null || p.isPassenger() || p.isSpectator()
                || p.isShiftKeyDown() || !p.getMainHandItem().isEmpty()) return;
        int stop=HubRailLine.pad(p.getX(),p.getY(),p.getZ());
        if (stop<0 || HubRailLine.pad(event.getHitVec().getLocation().x,HubRailLine.DECK,
                event.getHitVec().getLocation().z)!=stop) return;
        event.setCancellationResult(InteractionResult.SUCCESS);
        event.setCanceled(true);
        if (ClientHubPower.canBoard())
            mc.setScreen(new ClientHubRailScreen(stop));
        else p.displayClientMessage(Component.literal(HubStationSystems.RAIL_LOCKED),true);
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage()!=RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        var mc=Minecraft.getInstance();
        if (mc.player==null || !HubOrbitLift.station(mc.level)) return;
        if (art==null) art=new ClientHubTransit();
        var eye=event.getCamera().getPosition();
        art.eyeX=eye.x;
        art.eyeY=eye.y;
        art.eyeZ=eye.z;
        art.view.set(event.getPoseStack().last().pose()).translate((float)-eye.x,(float)-eye.y,(float)-eye.z);
        art.rotation.set(event.getCamera().rotation());
        art.frustum=event.getFrustum();
        float partial=event.getPartialTick();
        var p=mc.player;
        var pos=p.getEyePosition(partial);
        art.riderAngle=Double.NaN;
        art.parked=HubRailCabin.clientParked();
        if (p.getVehicle() instanceof ArmorStand seat && seat.isMarker() && seat.isInvisible()
                && Math.abs(pos.y-HubRailLine.FLOOR)<4)
            art.riderAngle=Math.atan2(pos.x-.5,pos.z-.5);
        art.signalAge=ClientHubEcho.age(HubEchoClock.Event.DRONE,partial);
        art.draw(mc.level.getGameTime(),partial,pos.x,pos.y,pos.z);
    }

    private void draw(long ticks,float partial,double x,double y,double z) {
        var shader=RenderSystem.getShader();
        var color=RenderSystem.getShaderColor();
        float r=color[0],g=color[1],b=color[2],a=color[3];
        try {
            hull.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
            glass.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR);
            scene(ticks,partial,x,y,z,ClientHubPower.frame().onStation());
            ClientHubObservatory.drive(this,ticks+(double)partial);
            RenderSystem.setShaderColor(1,1,1,1);
            RenderSystem.setShader(GameRenderer::getPositionColorShader);
            RenderSystem.enableDepthTest();
            RenderSystem.disableCull();
            RenderSystem.disableBlend();
            RenderSystem.depthMask(true);
            BufferUploader.drawWithShader(hull.end());
            if (plating.building()) {
                var panels=plating.end();
                int texture=RenderSystem.getShaderTexture(0);
                try {
                    RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
                    RenderSystem.setShaderTexture(0,DRONE);
                    BufferUploader.drawWithShader(panels);
                } finally {
                    RenderSystem.setShaderTexture(0,texture);
                    RenderSystem.setShader(GameRenderer::getPositionColorShader);
                }
            }
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            RenderSystem.depthMask(false);
            BufferUploader.drawWithShader(glass.end());
        } finally {
            frustum=null;
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.disableBlend();
            RenderSystem.setShaderColor(r,g,b,a);
            RenderSystem.setShader(()->shader);
        }
        text.endBatch();
    }

    @Override void vertex(float x,float y,float z,int color) {
        (color>>>24==255?hull:glass).vertex(view,x,y,z).color(color).endVertex();
    }

    @Override void skinVertex(float x,float y,float z,int tint,float u,float v) {
        // Oculus shares one textured program for both vanilla layouts and expects UV before color.
        if (!plating.building()) plating.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX_COLOR);
        plating.vertex(view,x,y,z).uv(u,v).color(tint).endVertex();
    }

    @Override boolean visible(double x,double y,double z,double s) {
        return frustum.isVisible(new AABB(x-s,y-s,z-s,x+s,y+s,z+s));
    }

    @Override void sign(double x,double y,double z,int stop,int wait) {
        if (eyeY>y+3 || Minecraft.getInstance().options.hideGui) return;
        var font=Minecraft.getInstance().font;
        Matrix4f m=new Matrix4f(view).translate((float)x,(float)y,(float)z).rotate(rotation).scale(-.025f,-.025f,.025f);
        String line="Монорельс  ·  "+HubRailLine.NAMES.get(stop);
        font.drawInBatch(line,-font.width(line)*.5f,0,wait<0?0xffffa066:0xff76ffcb,false,m,text,Font.DisplayMode.NORMAL,0xbf081320,LightTexture.FULL_BRIGHT);
        line=wait<0?"Нет питания  ·  Этап 4  /  UHV":
                !ClientHubPower.canBoard()?"Предпросмотр  ·  Посадка отключена":
                (wait==0?"Посадка":"Через "+((wait+19)/20)+" с")+"  ·  ПКМ по кругу пустой рукой";
        font.drawInBatch(line,-font.width(line)*.5f,12,-1,false,m,text,Font.DisplayMode.NORMAL,0xbf081320,LightTexture.FULL_BRIGHT);
    }
}
