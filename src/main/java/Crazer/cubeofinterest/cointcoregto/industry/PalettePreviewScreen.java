package Crazer.cubeofinterest.cointcoregto.industry;

import Crazer.cubeofinterest.cointcoregto.client.ClientHubConnectedLights;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ColorResolver;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.lighting.LevelLightEngine;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.registries.ForgeRegistries;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import static Crazer.cubeofinterest.cointcoregto.client.TravelUi.*;

/** Read-only local projection. Picking and face culling use the same filtered voxel volume. */
final class PalettePreviewScreen extends Screen {
    private static final int CYAN = 0xff63e6ff;
    private static final Direction[] SIDES = Direction.values();
    private final Screen parent;
    private final Consumer<Character> selectRow;
    private final ProjectWorksLayout shape;
    private final Map<Character, Group> groups = new LinkedHashMap<>();
    private final Volume volume = new Volume();
    private final List<Integer> layers = new ArrayList<>();
    private Control layerButton, modeButton;
    private int x, y, w, h, top, bottom, layer = -1;
    private char selected;
    private boolean focus;
    private float yaw = .55f, pitch = .34f, zoom = 1, offsetX, offsetY;
    private int dragging = -1;
    private double mouseStartX, mouseStartY;
    private boolean moved;
    private BakedModel generation;

    private static final class Group {
        final BlockState state;
        final ItemStack icon;
        final boolean selectable;
        final List<BlockPos> cells = new ArrayList<>();
        VertexBuffer mesh;
        boolean marker;

        Group(Block block, boolean selectable) {
            this.selectable = selectable;
            state = block.defaultBlockState();
            icon = new ItemStack(block);
        }
    }

    PalettePreviewScreen(Screen parent, String machineId, Map<Character, String> draft,
                         char selected, Consumer<Character> selectRow) {
        this(parent, machineId, PaletteCatalog.title(machineId), PaletteCatalog.layout(machineId), draft, selected, selectRow);
    }

    // A scanned shape can have an arbitrary anchor and its own material codes. Viewing a
    // draft must not install it in the server palette or alter the active machine in EMI.
    PalettePreviewScreen(Screen parent, StructureForm form, char highlight) {
        this(parent, form.id(), form.name(),
                new ProjectWorksLayout(form.width(), form.height(), form.depth(), form.aisles(),
                        form.blocks().keySet(), form.blocks()), form.blocks(), highlight == 0 ? 'X' : highlight, null);
        focus = highlight != 0;
    }

    private PalettePreviewScreen(Screen parent, String machineId, String title, ProjectWorksLayout layout,
                                 Map<Character,String> draft, char selected, Consumer<Character> selectRow) {
        super(Component.literal(title));
        this.parent = parent;
        this.selectRow = selectRow;
        this.selected = selected;
        shape = layout;
        for (int by = 0; by < shape.height(); by++) {
            boolean occupied = false;
            for (int bz = 0; bz < shape.depth(); bz++) {
                String row = shape.aisles()[bz][by];
                for (int bx = 0; bx < shape.width(); bx++) {
                    char code = row.charAt(bx);
                    if (code == ' ' || code == '#') continue;
                    groups.computeIfAbsent(code, c -> {
                        if (selectRow == null && c == 'X')
                            return new Group(Block.byItem(StructureForms.definition(machineId).asItem()), true);
                        var id = draft.get(c);
                        if (id == null) return new Group(PaletteCatalog.previewBlock(machineId, c), false);
                        return new Group(ForgeRegistries.BLOCKS.getValue(new ResourceLocation(id)), true);
                    }).cells.add(new BlockPos(bx, by, bz));
                    occupied = true;
                }
            }
            if (occupied) layers.add(by);
        }
        if (!groups.containsKey(selected) || !groups.get(selected).selectable) {
            this.selected = groups.keySet().stream().filter(draft::containsKey).findFirst().orElse('X');
        }
    }

    @Override public boolean isPauseScreen() { return false; }
    @Override public void onClose() { minecraft.setScreen(parent); }
    @Override public void removed() { release(); }

    private Control button(String label, int left, int pos, int width, boolean accent, Runnable action) {
        return addRenderableWidget(new Control(Component.literal(label), left, pos, width, accent, action));
    }

    @Override protected void init() {
        w = Math.min(620, width - 10);
        h = Math.min(400, height - 10);
        x = (width - w) / 2;
        y = (height - h) / 2;
        top = y + 34;
        bottom = y + h - 78;
        button("Назад", x+10, y+7, 54, false, this::onClose);
        button("Сброс вида", x+w-89, y+7, 79, false, () -> {
            yaw = .55f;
            pitch = .34f;
            zoom = 1;
            offsetX = offsetY = 0;
            focus = false;
            layer(-1);
        });
        int controls = bottom + 21;
        button("<", x+10, controls, 21, false, () -> step(-1));
        layerButton = button("", x+34, controls, 86, false, () -> layer(layer < 0 ? layers.get(0) : -1));
        button(">", x+123, controls, 21, false, () -> step(1));
        modeButton = button("", x+149, controls, Math.min(118,w-159), false, () -> focus = !focus);
        if (selectRow != null) {
            var chooseButton = button("Выбрать", x+w-98, bottom+49, 88, true, () -> {
                onClose();
                selectRow.accept(selected);
            });
            chooseButton.active = groups.get(selected).selectable;
        }
    }

    private void step(int direction) {
        int i = layers.indexOf(layer);
        if (i == -1) i = direction > 0 ? 0 : layers.size()-1;
        else i = Math.floorMod(i + direction, layers.size());
        layer(layers.get(i));
    }

    private void layer(int next) {
        if (next != layer) {
            layer = next;
            release();
        }
    }

    private boolean inside(double mx, double my) {
        return mx >= x+10 && mx < x+w-10 && my >= top && my < bottom;
    }

    @Override public boolean mouseScrolled(double mx, double my, double delta) {
        if (!inside(mx,my)) return super.mouseScrolled(mx,my,delta);
        if (hasShiftDown()) step(delta > 0 ? 1 : -1);
        else {
            float next = Mth.clamp(zoom * (float)Math.pow(1.16, delta), .4f, 15);
            // Keep the point under the cursor fixed while zooming.
            offsetX += (mx - x - w*.5 - offsetX) * (1 - next / zoom);
            offsetY += (my - (top+bottom)*.5 - offsetY) * (1 - next / zoom);
            zoom = next;
        }
        return true;
    }

    @Override public boolean mouseClicked(double mx, double my, int key) {
        if (!inside(mx,my) || (key != 0 && key != 1)) return super.mouseClicked(mx,my,key);
        dragging = key;
        mouseStartX = mx;
        mouseStartY = my;
        moved = false;
        return true;
    }

    @Override public boolean mouseDragged(double mx, double my, int key, double dx, double dy) {
        if (key != dragging) return super.mouseDragged(mx,my,key,dx,dy);
        moved |= Math.abs(mx-mouseStartX) + Math.abs(my-mouseStartY) > 2;
        if (key == 0) {
            yaw += dx * .012;
            pitch = Mth.clamp(pitch + (float)dy * .012f, -Mth.HALF_PI, Mth.HALF_PI);
        } else {
            offsetX += dx;
            offsetY += dy;
        }
        return true;
    }

    @Override public boolean mouseReleased(double mx, double my, int key) {
        if (key != dragging) return super.mouseReleased(mx,my,key);
        dragging = -1;
        if (key == 0 && !moved && inside(mx,my)) {
            var hit = pick(mx,my,transform());
            if (hit != null && groups.get(hit).selectable) {
                selected = hit;
                focus = true;
            }
        }
        return true;
    }

    private Matrix4f transform() {
        float c = Math.abs(Mth.cos(yaw)), s = Math.abs(Mth.sin(yaw));
        float dx = c*shape.width() + s*shape.depth();
        float dy = Math.abs(Mth.cos(pitch)) * (layer < 0 ? shape.height() : 1)
                + Math.abs(Mth.sin(pitch)) * (c*shape.depth() + s*shape.width());
        float scale = zoom * Math.min((w-32)/dx, (bottom-top-10)/dy);
        // Keep the entire depth between the panel and the GUI tooltip plane even at maximum zoom.
        float depth = 170f / (shape.width()+shape.height()+shape.depth());
        return new Matrix4f().translation(x+w*.5f+offsetX, (top+bottom)*.5f+offsetY, 100)
                .scale(scale, -scale, depth).rotateX(pitch).rotateY(yaw)
                .translate(-shape.width()*.5f, layer < 0 ? -shape.height()*.5f : -layer-.5f, -shape.depth()*.5f);
    }

    private Character pick(double mx, double my, Matrix4f transform) {
        var inv = new Matrix4f(transform).invert();
        var from = new Vec3(inv.transformPosition((float)mx, (float)my, 200, new Vector3f()));
        var to = new Vec3(inv.transformPosition((float)mx, (float)my, 0, new Vector3f()));
        return BlockGetter.traverseBlocks(from, to, volume, Volume::code, v -> null);
    }

    @Override public void render(GuiGraphics g, int mx, int my, float delta) {
        renderBackground(g);
        panel(g,x,y,w,h);
        shortened(g,font,getTitle(),x+73,y+13,w-170,TEXT);
        g.fillGradient(x+10,top,x+w-10,bottom,0xff081526,0xff122b44);
        for (int i = x+10; i < x+w-10; i+=24) g.fill(i,top,i+1,bottom,0xff163049);
        for (int j = top; j < bottom; j+=24) g.fill(x+10,j,x+w-10,j+1,0xff163049);
        Matrix4f transform = transform();
        drawScene(g,transform);
        layerButton.setMessage(Component.literal(layer < 0 ? "Все слои" : "Слой " + (layer+1) + "/" + shape.height()));
        modeButton.setMessage(Component.literal(focus ? "Без подсветки" : "Подсветить " + selected));
        String help = w < 450 ? "ЛКМ · поворот     ПКМ · сдвиг     Колесо · зум"
                : "Клик · выбор    ЛКМ · поворот    ПКМ · сдвиг    Колесо · зум    Shift + колесо · слой";
        shortened(g,font,Component.literal(help),x+12,bottom+6,w-24,MUTED);
        if (w >= 385) {
            String dimensions = shape.width()+" × "+shape.height()+" × "+shape.depth();
            String status = Math.round(100*zoom)+"%" + (w >= 465 ? "    ·    "+dimensions : "");
            shortened(g,font,Component.literal(status),x+277,bottom+27,w-289,CYAN);
        }
        var group = groups.get(selected);
        g.fill(x+10,bottom+44,x+w-10,bottom+45,0xff284463);
        g.renderItem(group.icon,x+11,bottom+51);
        shortened(g,font,Component.literal(selected+"  ·  "+group.cells.size()+" × ")
                .append(ZenithProjection.materialName(group.icon)),x+33,bottom+55,w-(selectRow == null ? 46 : 136),CYAN);
        super.render(g,mx,my,delta);
        if (inside(mx,my) && dragging < 0) {
            var code = pick(mx,my,transform);
            if (code != null) {
                Group hit = groups.get(code);
                String hint = hit.selectable ? "ЛКМ · выделить группу" : "Фиксированный блок";
                if (hit.marker) hint += " · условная модель";
                g.renderComponentTooltip(font,List.of(Component.literal(code+"  ·  ")
                        .append(ZenithProjection.materialName(hit.icon)),Component.literal("§7"+hint)),mx,my);
            }
        }
    }

    private void drawScene(GuiGraphics g, Matrix4f transform) {
        g.flush();
        var view = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(g.pose().last().pose()).mul(transform);
        int atlas = RenderSystem.getShaderTexture(0);
        g.enableScissor(x+10,top,x+w-10,bottom);
        try {
            var current = minecraft.getModelManager().getMissingModel();
            if (generation != current) {
                release();
                bake();
                generation = current;
            }
            RenderSystem.setShaderTexture(0,InventoryMenu.BLOCK_ATLAS);
            RenderSystem.enableDepthTest();
            RenderSystem.enableCull();
            RenderSystem.depthMask(true);
            RenderSystem.enableBlend();
            RenderSystem.defaultBlendFunc();
            for (var entry : groups.entrySet()) {
                var mesh = entry.getValue().mesh;
                if (mesh == null) continue;
                if (focus && entry.getKey() != selected) RenderSystem.setShaderColor(.21f,.31f,.42f,1);
                else RenderSystem.setShaderColor(1,1,1,1);
                mesh.bind();
                mesh.drawWithShader(view,RenderSystem.getProjectionMatrix(),GameRenderer.getPositionColorTexShader());
            }
        } finally {
            VertexBuffer.unbind();
            RenderSystem.setShaderColor(1,1,1,1);
            RenderSystem.disableBlend();
            RenderSystem.setShaderTexture(0,atlas);
            g.disableScissor();
        }
    }

    private void release() {
        for (var group : groups.values()) {
            if (group.mesh != null) group.mesh.close();
            group.mesh = null;
        }
        generation = null;
    }

    // One static buffer per material, no rebake while spinning, zooming or changing the selection.
    private void bake() {
        var out = new BufferBuilder(256 * 1024);
        var pose = new PoseStack();
        var random = RandomSource.create(42);
        var near = new BlockPos.MutableBlockPos();
        for (var group : groups.values()) {
            if (layer >= 0 && group.cells.stream().noneMatch(p -> p.getY() == layer)) continue;
            // Some GT parts render only with a live block entity. A missing preview
            // should not prevent editing the other materials in a complete machine.
            if (!group.marker) {
                try {
                    var model = minecraft.getBlockRenderer().getBlockModel(group.state);
                    group.marker = model == minecraft.getModelManager().getMissingModel()
                            || model.isCustomRenderer() || !hasGeometry(group.state,model,random);
                    if (!group.marker) emit(group,model,out,pose,random,near);
                } catch (RuntimeException error) {
                    com.mojang.logging.LogUtils.getLogger().warn("No static preview for {}",group.state,error);
                    group.marker = true;
                    out = new BufferBuilder(256 * 1024);
                }
            }
            if (group.marker) emit(group,minecraft.getBlockRenderer().getBlockModel(Blocks.IRON_BLOCK.defaultBlockState()),
                    out,pose,random,near);
            var buffer = out.endOrDiscardIfEmpty();
            if (buffer == null) continue;
            group.mesh = new VertexBuffer(VertexBuffer.Usage.STATIC);
            group.mesh.bind();
            group.mesh.upload(buffer);
        }
    }

    private void emit(Group group, BakedModel model, BufferBuilder out, PoseStack pose,
                      RandomSource random, BlockPos.MutableBlockPos near) {
        var state = group.marker ? Blocks.IRON_BLOCK.defaultBlockState() : group.state;
        out.begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_COLOR_TEX);
        for (BlockPos pos : group.cells) {
            if (layer >= 0 && pos.getY() != layer) continue;
            pose.setIdentity();
            pose.translate(pos.getX(),pos.getY(),pos.getZ());
            var data = model instanceof ClientHubConnectedLights
                    ? model.getModelData(volume,pos,state,ModelData.EMPTY) : ModelData.EMPTY;
            for (int i = 0; i <= SIDES.length; i++) {
                var face = i == SIDES.length ? null : SIDES[i];
                if (face != null) {
                    var other = volume.getBlockState(near.setWithOffset(pos,face));
                    if (other.canOcclude() || state.skipRendering(other,face)) continue;
                }
                random.setSeed(42);
                for (var q : model.getQuads(state,face,random,data,null)) {
                    float shade = volume.getShade(q.getDirection(),q.isShade() && state.getLightEmission() == 0);
                    int rgb = q.isTinted() ? minecraft.getBlockColors().getColor(state,null,null,q.getTintIndex())
                            : group.marker ? 0x7db7cc : 0xffffff;
                    out.putBulkData(pose.last(),q,shade*((rgb>>16)&255)/255,shade*((rgb>>8)&255)/255,
                            shade*(rgb&255)/255,LightTexture.FULL_BRIGHT,OverlayTexture.NO_OVERLAY);
                }
            }
        }
    }

    private static boolean hasGeometry(BlockState state, BakedModel model, RandomSource random) {
        for (int i = 0; i <= SIDES.length; i++) {
            random.setSeed(42);
            if (!model.getQuads(state,i == SIDES.length ? null : SIDES[i],random,ModelData.EMPTY,null).isEmpty())
                return true;
        }
        return false;
    }

    /** A view of the draft for connected panels. Never places or reads a block in the world. */
    private final class Volume implements BlockAndTintGetter {
        Character code(BlockPos p) {
            int x = p.getX(), y = p.getY(), z = p.getZ();
            if (x < 0 || y < 0 || z < 0 || x >= shape.width() || y >= shape.height() || z >= shape.depth()
                    || layer >= 0 && layer != y) return null;
            char c = shape.aisles()[z][y].charAt(x);
            return c == ' ' || c == '#' ? null : c;
        }
        @Override public BlockState getBlockState(BlockPos p) {
            var group = groups.get(code(p));
            return group == null ? Blocks.AIR.defaultBlockState() : group.state;
        }
        @Override public FluidState getFluidState(BlockPos p) { return getBlockState(p).getFluidState(); }
        @Override public BlockEntity getBlockEntity(BlockPos p) { return null; }
        @Override public int getHeight() { return shape.height(); }
        @Override public int getMinBuildHeight() { return 0; }
        @Override public LevelLightEngine getLightEngine() { return minecraft.level.getLightEngine(); }
        @Override public int getBlockTint(BlockPos p, ColorResolver resolver) { return 0xffffff; }
        @Override public float getShade(Direction side, boolean shade) {
            if (!shade) return 1f;
            return switch (side) {
                case DOWN -> .56f;
                case UP -> 1f;
                case NORTH, SOUTH -> .88f;
                case EAST, WEST -> .73f;
            };
        }
    }
}
