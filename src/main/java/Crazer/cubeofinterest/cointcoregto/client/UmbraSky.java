package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.UmbraTransit;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.DimensionSpecialEffects;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterDimensionSpecialEffectsEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.joml.Matrix4f;

/** North points at the lens, so it remains in view while walking towards the vein. */
@Mod.EventBusSubscriber(modid="cointcoregto", value=Dist.CLIENT, bus=Mod.EventBusSubscriber.Bus.MOD)
public final class UmbraSky extends DimensionSpecialEffects {
    private final ResourceLocation sky;
    private final Vec3 fog;
    private static final int COLS=96, ROWS=48;

    private UmbraSky(String texture, Vec3 fog) {
        super(Float.NaN, false, SkyType.END, false, true);
        this.sky = new ResourceLocation("cointcoregto", texture);
        this.fog = fog;
    }
    @SubscribeEvent public static void register(RegisterDimensionSpecialEffectsEvent event) {
        event.register(UmbraTransit.UMBRA.location(), new UmbraSky("textures/parallax/cosmos.png", new Vec3(.48,.27,.68)));
        event.register(new ResourceLocation("cointcoregto","orbit"),
                new UmbraSky("textures/horizon/orbit.png", new Vec3(.012,.024,.056)));
    }

    @Override public Vec3 getBrightnessDependentFogColor(Vec3 color, float sun) { return fog; }
    @Override public void adjustLightmapColors(ClientLevel level, float partialTicks, float skyDarken,
                                               float flicker, float skyLight, int x, int y, org.joml.Vector3f colors) {
        if (Crazer.cubeofinterest.cointcoregto.HubOrbitLift.station(level)) ClientHubPower.adjust(x,colors);
        if(level.dimension()==UmbraTransit.UMBRA) {
            float d=ClientHubUmbraEvent.dim(net.minecraft.Util.getMillis());
            if(d>0)colors.mul(1-.92f*d,1-.93f*d,1-.78f*d);
        }
    }
    @Override public boolean isFoggyAt(int x,int z) { return false; }
    @Override public float[] getSunriseColor(float time,float partial) { return null; }

    @Override public boolean renderSky(ClientLevel level, int ticks, float partial, PoseStack stack,
                                      Camera camera, Matrix4f projection, boolean foggy, Runnable setupFog) {
        setupFog.run();
        if (foggy || camera.getFluidInCamera()!=net.minecraft.world.level.material.FogType.NONE) return true;
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        try {
            RenderSystem.setShader(GameRenderer::getPositionTexShader);
            float d=level.dimension()==UmbraTransit.UMBRA?ClientHubUmbraEvent.dim(net.minecraft.Util.getMillis()):0;
            RenderSystem.setShaderColor(1-.96f*d,1-.96f*d,1-.87f*d,1);
            RenderSystem.setShaderTexture(0,sky);
            var vertices=Tesselator.getInstance().getBuilder();
            vertices.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
            var matrix=stack.last().pose();
            for(int i=0;i<COLS;i++) for(int j=0;j<ROWS;j++){
                skyVertex(vertices,matrix,i,j);
                skyVertex(vertices,matrix,i,j+1);
                skyVertex(vertices,matrix,i+1,j+1);
                skyVertex(vertices,matrix,i+1,j);
            }
            BufferUploader.drawWithShader(vertices.end());
            RenderSystem.setShaderColor(1,1,1,1);
            ClientHubEcho.sky(level,matrix,projection,partial);
        } finally {
            RenderSystem.setShaderColor(1,1,1,1);
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
        }
        return true;
    }

    private static final float[] RING=new float[COLS+1], DEPTH=new float[COLS+1],
            Y=new float[ROWS+1], RADIUS=new float[ROWS+1];
    static {
        for(int i=0;i<=COLS;i++) {
            double a=2*Math.PI*i/COLS-Math.PI;
            RING[i]=(float)Math.sin(a);
            DEPTH[i]=(float)-Math.cos(a);
        }
        for(int i=0;i<=ROWS;i++) {
            double a=Math.PI*i/ROWS;
            Y[i]=(float)(40*Math.cos(a));
            RADIUS[i]=(float)(40*Math.sin(a));
        }
    }
    private static void skyVertex(BufferBuilder b,Matrix4f m,int i,int j) {
        b.vertex(m,RING[i]*RADIUS[j],Y[j],DEPTH[i]*RADIUS[j]).uv((float)i/COLS,(float)j/ROWS).endVertex();
    }
}
