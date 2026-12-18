package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import Crazer.cubeofinterest.cointcoregto.HubOrbitLift;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.model.BakedModelWrapper;
import net.minecraftforge.client.model.IQuadTransformer;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.model.data.ModelProperty;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;

/** Connected strips use one solid face per exposed side. No extra render pass, block states or world migration. */
@Mod.EventBusSubscriber(modid=CointCoreGTO.MODID, bus=Mod.EventBusSubscriber.Bus.MOD, value=Dist.CLIENT)
public final class ClientHubConnectedLights extends BakedModelWrapper<BakedModel> {
    private static final String MOD = CointCoreGTO.MODID;
    private static final ModelProperty<Long> CONNECTIONS = new ModelProperty<>();
    private static final long SIGN = -1;
    private static final List<String> STYLES = List.of("cyan", "amber", "white", "sea_lantern", "ochre_froglight");
    private static final List<String> PANELS = List.of("glass", "light_cyan", "light_amber", "casing", "reinforced", "service");
    private final Sheet sheet;
    private final BakedModel signBacking;

    private ClientHubConnectedLights(BakedModel base, Sheet sheet, BakedModel signBacking) {
        super(base);
        this.sheet = sheet;
        this.signBacking = signBacking;
    }

    private static ResourceLocation atlas(String style) {
        return ResourceLocation.tryParse(MOD + ":block/orbit_ctm_" + style);
    }

    private static ResourceLocation panelAtlas(String panel) {
        return ResourceLocation.tryParse(MOD + ":block/odyssey/ctm_" + panel);
    }

    @SubscribeEvent
    public static void register(ModelEvent.RegisterAdditional event) {
        for (String style : STYLES) event.register(atlas(style));
        // The lightweight hub has station lights but no industrial blocks or panel atlases.
        if (ForgeRegistries.BLOCKS.containsKey(ResourceLocation.tryParse(MOD + ":odyssey_glass"))) {
            for (String panel : PANELS) event.register(panelAtlas(panel));
        }
    }

    @SubscribeEvent
    public static void bake(ModelEvent.ModifyBakingResult event) {
        var models = event.getModels();
        var backing = models.get(new ModelResourceLocation(MOD, "orbit_keel", ""));
        for (String style : STYLES) {
            var id = atlas(style);
            var template = models.get(id);
            if (template == null || !template.getParticleIcon().contents().name().equals(id)) continue;
            boolean lamp = style.equals("sea_lantern") || style.equals("ochre_froglight");
            var sheet = Sheet.bake(template, lamp ? Mode.STATION_LAMP : Mode.STRIP);
            if (sheet == null) continue;
            var variants = style.equals("ochre_froglight") ? List.of("axis=x", "axis=y", "axis=z") : List.of("");
            for (String variant : variants) {
                var key = new ModelResourceLocation(lamp ? "minecraft" : MOD, lamp ? style : "orbit_" + style, variant);
                models.computeIfPresent(key, (k, base) -> new ClientHubConnectedLights(base, sheet, backing));
            }
        }
        for (String panel : PANELS) {
            var id = panelAtlas(panel);
            var template = models.get(id);
            if (template == null || !template.getParticleIcon().contents().name().equals(id)) continue;
            var sheet = Sheet.bake(template, Mode.PANEL);
            if (sheet == null) continue;
            var key = new ModelResourceLocation(MOD, "odyssey_" + panel, "");
            models.computeIfPresent(key, (k, base) -> new ClientHubConnectedLights(base, sheet, null));
        }
    }

    @Override
    public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData input) {
        var base = super.getModelData(level, pos, state, input);
        if (sheet.mode == Mode.STATION_LAMP) {
            // Keep vanilla lamps everywhere outside the station, including on both planets.
            if (!HubOrbitLift.station(Minecraft.getInstance().level)) return base;
            if (signBacking != null && isLetter(pos)) return base.derive().with(CONNECTIONS, SIGN).build();
        }
        var near = new BlockPos.MutableBlockPos();
        long flags = 0;
        for (var sample : sheet.mode == Mode.STRIP ? ClientHubLightPattern.STRIPS : ClientHubLightPattern.LAMPS) {
            if (level.getBlockState(near.setWithOffset(pos, sample.offset())).is(state.getBlock())) flags |= sample.flags();
        }
        return flags == 0 ? base : base.derive().with(CONNECTIONS, flags).build();
    }

    // Only the old five rows of luminous lettering behind the departure screens. Preserve their frames.
    static boolean isLetter(BlockPos p) {
        int x = Math.abs(p.getX());
        return p.getZ() == 112 && x >= 13 && x <= 39 && p.getY() >= 121 && p.getY() <= 125;
    }

    @Override
    public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource random, ModelData data, RenderType type) {
        Long links = data.get(CONNECTIONS);
        if (links != null) {
            if (links == SIGN) return signBacking.getQuads(state, side, random, data, type);
            if (side != null) {
                int tile = ClientHubLightPattern.tile(links, side);
                // Joined lamps also use the diffuser on their end caps at stairs and corners.
                if (tile != 0 || sheet.mode == Mode.STATION_LAMP) return sheet.faces.get(side.ordinal() * sheet.count + tile);
            }
        }
        return super.getQuads(state, side, random, data, type);
    }

    private enum Mode { STATION_LAMP, STRIP, PANEL }

    private record Sheet(Mode mode, int count, List<List<BakedQuad>> faces) {
        static Sheet bake(BakedModel model, Mode mode) {
            int count = mode == Mode.STRIP ? 47 : 16;
            var result = new ArrayList<List<BakedQuad>>(6 * count);
            var rand = RandomSource.create(0);
            for (var face : Direction.values()) {
                var quads = model.getQuads(null, face, rand);
                if (quads.size() != 1) return null;
                for (int tile = 0; tile < count; tile++)
                    result.add(List.of(subtile(quads.get(0), tile, mode == Mode.STRIP ? 8 : 4)));
            }
            return new Sheet(mode, count, List.copyOf(result));
        }

        private static BakedQuad subtile(BakedQuad face, int tile, int columns) {
            var vertices = face.getVertices().clone();
            var sprite = face.getSprite();
            for (int u = IQuadTransformer.UV0; u < vertices.length; u += IQuadTransformer.STRIDE) {
                float x = sprite.getUOffset(Float.intBitsToFloat(vertices[u]));
                float y = sprite.getVOffset(Float.intBitsToFloat(vertices[u+1]));
                vertices[u] = Float.floatToRawIntBits(sprite.getU((16 * (tile % columns) + x) / columns));
                vertices[u+1] = Float.floatToRawIntBits(sprite.getV((16 * (tile / columns) + y) / columns));
            }
            return new BakedQuad(vertices, face.getTintIndex(), face.getDirection(), sprite, face.isShade(), face.hasAmbientOcclusion());
        }
    }
}
