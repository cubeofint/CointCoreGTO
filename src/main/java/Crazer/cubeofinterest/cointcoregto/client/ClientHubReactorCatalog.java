package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorMaterial;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.level.material.Fluid;
import net.minecraftforge.fluids.FluidStack;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Client-only registry search. Never send a stack, its NBT or a client-supplied list of aliases. */
final class ClientHubReactorCatalog {
    private final Iterator<Item> registry=ForgeRegistries.ITEMS.iterator();
    private final Iterator<Fluid> fluids=ForgeRegistries.FLUIDS.iterator();
    private final List<Entry> liquids=new ArrayList<>();
    private boolean liquid;
    private final List<Entry> all=new ArrayList<>();
    private final List<Entry> matches=new ArrayList<>();
    private final Map<String,Entry> bag=new LinkedHashMap<>();
    private String query="";
    private boolean inventory;
    private int searched;

    record Entry(String id, ItemStack stack, String name, String search) {
        List<String> tags() {
            if (HubReactorMaterial.liquid(id)) return List.of();
            return stack.getTags().map(t->t.location().toString()).filter(HubReactorMaterial::valid).sorted().toList();
        }
    }

    static ItemStack icon(String id) {
        if (HubReactorMaterial.RESONANCE.equals(id)) id="cointcoregto:umbra_crystal";
        if (HubReactorMaterial.liquid(id)) return new ItemStack(net.minecraft.world.item.Items.BUCKET);
        var item=ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse(id));
        if ((item==null || item==net.minecraft.world.item.Items.AIR) && id.equals(HubReactorMaterial.STEEL))
            item=ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse(HubReactorMaterial.OTHER_STEEL));
        return item==null?ItemStack.EMPTY:new ItemStack(item);
    }
    // Share the recipe source with the GT loader. No fixed goals or prices in the screen.
    private static final class Batches {
        static final java.util.Map<String,com.google.gson.JsonObject> BY_OUTPUT=new java.util.HashMap<>();
        static {
            var source=Crazer.cubeofinterest.cointcoregto.ProjectParts.RECIPES;
            for(var entry:com.google.gson.JsonParser.parseString(source).getAsJsonObject().getAsJsonArray("recipes")) {
                var recipe=entry.getAsJsonObject();
                if(recipe.has("part")) BY_OUTPUT.put(recipe.getAsJsonArray("item_outputs").get(0)
                        .getAsJsonObject().get("item").getAsString(),recipe);
            }
        }
    }

    static String ingredients(String id) {
        if(!id.startsWith("cointcoregto:project/"))return "";
        var recipe=Batches.BY_OUTPUT.get(id);
        if(recipe==null)return "";
        String machine=recipe.get("type").getAsString();
        int batch=recipe.getAsJsonArray("item_outputs").get(0).getAsJsonObject().get("count").getAsInt();
        var text=new StringBuilder("\n§6").append(display(icon(machine),machine)).append("  ·  выход ×").append(batch).append("§r");
        for(var element:recipe.getAsJsonArray("item_inputs")) {
            var ingredient=element.getAsJsonObject();
            String item=ingredient.get("item").getAsString();
            var stack=icon(item);
            text.append("\n  ").append(ingredient.get("count").getAsInt()).append(" × ")
                    .append(stack.isEmpty()?item:display(stack,item));
        }
        return text.toString();
    }

    static boolean openRecipe(String id,ItemStack stack) {
        if(HubReactorMaterial.liquid(id)) {
            var input=fluid(id);
            if(input.isEmpty())return false;
            dev.emi.emi.api.EmiApi.displayRecipes(dev.emi.emi.api.stack.EmiStack.of(input.getFluid(),1000L));
        } else dev.emi.emi.api.EmiApi.displayRecipes(dev.emi.emi.api.stack.EmiStack.of(stack));
        return true;
    }

    static String name(HubReactorMaterial mat,ItemStack icon) {
        if (mat.liquid()) return fluidName(mat.id())+" · мБ";
        String known=mat.label();
        return !known.equals(mat.id()) || icon.isEmpty()?known:display(icon,mat.id());
    }
    private static FluidStack fluid(String id) {
        var value=ForgeRegistries.FLUIDS.getValue(ResourceLocation.tryParse(HubReactorMaterial.registryId(id)));
        return value==null?FluidStack.EMPTY:new FluidStack(value,1000);
    }
    private static String fluidName(String id) {
        try {
            var f=fluid(id);
            if (!f.isEmpty()) return f.getDisplayName().getString();
        } catch (RuntimeException | LinkageError ignored) {}
        return HubReactorMaterial.registryId(id);
    }
    static void draw(GuiGraphics g,String id,ItemStack stack,int x,int y) {
        if (HubReactorMaterial.liquid(id)) try {
            var f=fluid(id);
            var ext=net.minecraftforge.client.extensions.common.IClientFluidTypeExtensions.of(f.getFluid());
            var texture=ext.getStillTexture(f);
            if (texture!=null && !f.isEmpty()) {
                var sprite=Minecraft.getInstance().getTextureAtlas(net.minecraft.world.inventory.InventoryMenu.BLOCK_ATLAS).apply(texture);
                int tint=ext.getTintColor(f);
                g.blit(x+1,y+1,0,14,14,sprite,(tint>>16&255)/255f,(tint>>8&255)/255f,(tint&255)/255f,1);
                return;
            }
        } catch (RuntimeException | LinkageError ignored) {}
        g.renderItem(stack,x,y);
    }
    private static String display(ItemStack stack,String fallback) {
        try { return stack.getHoverName().getString(); }
        catch (RuntimeException | LinkageError badTranslation) { return fallback; }
    }
    static Entry entry(String id) {
        var stack=icon(id);
        var name=HubReactorMaterial.liquid(id)?fluidName(id)+" · мБ":display(stack,id);
        return new Entry(id,stack,name,(id+" "+name).toLowerCase(Locale.ROOT));
    }

    void filter(String text,boolean fromBag,boolean liquid) {
        this.liquid=liquid;
        inventory=fromBag;
        query=text.strip().toLowerCase(Locale.ROOT);
        matches.clear();
        searched=0;
        if (inventory) {
            bag.clear();
            var player=Minecraft.getInstance().player;
            if (player!=null) for (var stack:player.getInventory().items) {
                if (stack.isEmpty()) continue;
                var key=ForgeRegistries.ITEMS.getKey(stack.getItem());
                if (key!=null && HubReactorMaterial.valid(key.toString())) bag.computeIfAbsent(key.toString(),ClientHubReactorCatalog::entry);
            }
            for (var e:bag.values()) match(e);
        } else tick();
    }

    private void match(Entry entry) {
        if (entry.id().equals(query) || entry.name().equalsIgnoreCase(query)) matches.add(0,entry);
        else if (entry.search().contains(query)) matches.add(entry);
    }

    // Large GT registries contain tens of thousands of entries. Resolve names in short slices on the render thread.
    void tick() {
        if (inventory) return;
        var list=liquid?liquids:all;
        long until=System.nanoTime()+2_000_000L;
        while (System.nanoTime()<until) {
            if (searched<list.size()) { match(list.get(searched++)); continue; }
            if (liquid) {
                if (!fluids.hasNext()) break;
                var f=fluids.next();
                var key=ForgeRegistries.FLUIDS.getKey(f);
                if (key==null || !f.defaultFluidState().isSource()) continue;
                var id=HubReactorMaterial.fluid(key.toString());
                if (HubReactorMaterial.resource(id)) liquids.add(entry(id));
                continue;
            }
            if (!registry.hasNext()) break;
            var item=registry.next();
            var key=ForgeRegistries.ITEMS.getKey(item);
            if (key==null || !HubReactorMaterial.valid(key.toString())) continue;
            try {
                var e=entry(key.toString());
                if (!e.stack().isEmpty() && !e.stack().hasTag()) all.add(e);
            } catch (RuntimeException | LinkageError ignored) {
                // Some display-only items cannot construct a plain stack.
            }
        }
    }
    boolean scanning() { return !inventory && (liquid ? fluids.hasNext() || searched<liquids.size() : registry.hasNext() || searched<all.size()); }
    List<Entry> results() { return matches; }
}
