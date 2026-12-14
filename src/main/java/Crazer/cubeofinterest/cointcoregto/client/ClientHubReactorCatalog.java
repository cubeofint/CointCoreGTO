package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorMaterial;
import net.minecraft.client.Minecraft;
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
    private final List<Entry> all=new ArrayList<>();
    private final List<Entry> matches=new ArrayList<>();
    private final Map<String,Entry> bag=new LinkedHashMap<>();
    private String query="";
    private boolean inventory;
    private int searched;

    record Entry(String id, ItemStack stack, String name, String search) {
        List<String> tags() {
            return stack.getTags().map(t->t.location().toString()).filter(HubReactorMaterial::valid).sorted().toList();
        }
    }

    static ItemStack icon(String id) {
        var item=ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse(id));
        if ((item==null || item==net.minecraft.world.item.Items.AIR) && id.equals(HubReactorMaterial.STEEL))
            item=ForgeRegistries.ITEMS.getValue(ResourceLocation.tryParse(HubReactorMaterial.OTHER_STEEL));
        return item==null?ItemStack.EMPTY:new ItemStack(item);
    }
    static String name(HubReactorMaterial mat,ItemStack icon) {
        String known=mat.label();
        return !known.equals(mat.id()) || icon.isEmpty()?known:display(icon,mat.id());
    }
    private static String display(ItemStack stack,String fallback) {
        try { return stack.getHoverName().getString(); }
        catch (RuntimeException | LinkageError badTranslation) { return fallback; }
    }
    static Entry entry(String id) {
        var stack=icon(id);
        var name=display(stack,id);
        return new Entry(id,stack,name,(id+" "+name).toLowerCase(Locale.ROOT));
    }

    void filter(String text,boolean fromBag) {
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
        long until=System.nanoTime()+2_000_000L;
        while (System.nanoTime()<until) {
            if (searched<all.size()) { match(all.get(searched++)); continue; }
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
    boolean scanning() { return !inventory && (registry.hasNext() || searched<all.size()); }
    List<Entry> results() { return matches; }
}
