package Crazer.cubeofinterest.cointcoregto;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.registries.ForgeRegistries;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

final class HubWardrobeGame {
    private static final String REVISION = "cointcore_hub_wardrobe_revision";
    private static final ThreadLocal<Boolean> NATIVE_CATALOG = new ThreadLocal<>();
    private static Bindings api;

    private HubWardrobeGame() {}

    static long revision(ServerPlayer player) {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getLong(REVISION);
    }

    static HubWardrobe.Catalog catalog(ServerPlayer player) throws ReflectiveOperationException {
        Bindings methods = api();
        Object menu = methods.forPlayer().invoke(null, player);
        List<String> medals = strings(methods.medals().invoke(menu));
        Map<String, HubWardrobe.Choice> choices = new HashMap<>();
        for (String id : strings(methods.usable().invoke(menu))) {
            Optional<?> found = (Optional<?>) methods.item().invoke(null, id);
            if (found.isEmpty()) continue;
            choices.put(id, choice(methods, found.get(), id));
        }
        return new HubWardrobe.Catalog(medals, choices);
    }

    static HubWardrobe.Catalog nativeCatalog(ServerPlayer player) throws ReflectiveOperationException {
        NATIVE_CATALOG.set(true);
        try {
            return catalog(player);
        } finally {
            NATIVE_CATALOG.remove();
        }
    }

    static boolean checkingNativeCatalog() {
        return Boolean.TRUE.equals(NATIVE_CATALOG.get());
    }

    static Map<String, HubWardrobe.Choice> shopChoices() throws ReflectiveOperationException {
        Bindings methods = api();
        Class<?> cosmeticItem = Class.forName("com.coint.cosmetics.api.CosmeticItem");
        Method premium = cosmeticItem.getMethod("isPremium");
        Method hidden = cosmeticItem.getMethod("hiddenFromMenu");
        Map<String, HubWardrobe.Choice> choices = new HashMap<>();
        for (var entry : ForgeRegistries.ITEMS.getEntries()) {
            var id = entry.getKey().location();
            var item = entry.getValue();
            if (id.getNamespace().equals("coint_cosmetics") && cosmeticItem.isInstance(item)
                    && (boolean) premium.invoke(item) && !(boolean) hidden.invoke(item)) {
                choices.put(id.getPath(), choice(methods, item, id.getPath()));
            }
        }
        return Map.copyOf(choices);
    }

    private static HubWardrobe.Choice choice(Bindings methods, Object item, String id) throws ReflectiveOperationException {
        String slot = (String) methods.categoryId().invoke(methods.category().invoke(item));
        List<String> variants = new ArrayList<>();
        String defaultVariant = "";
        if (methods.palette().getDeclaringClass().isInstance(item)) {
            for (Object variant : (List<?>) methods.palette().invoke(item)) {
                variants.add((String) methods.variantId().invoke(variant));
            }
            Object fallback = methods.defaultVariant().invoke(item);
            if (!variants.isEmpty()) defaultVariant = fallback == null ? variants.get(0) : (String) methods.variantId().invoke(fallback);
        }
        return new HubWardrobe.Choice(slot, variants, defaultVariant, "back".equals(slot) && id.startsWith("winter_wings"));
    }

    static void apply(ServerPlayer player, long revision, String encoded) throws ReflectiveOperationException {
        Bindings methods = api();
        CompoundTag existing = player.getPersistentData().getCompound(HubCosmeticLook.ROOT_KEY).copy();
        CompoundTag previous = HubCosmeticLook.sanitize(existing);
        CompoundTag next = HubCosmeticLook.decode(encoded);
        for (String slot : previous.getAllKeys()) {
            if (!next.contains(slot)) existing.remove(slot);
        }
        for (String slot : next.getAllKeys()) {
            CompoundTag stack = next.getCompound(slot);
            CompoundTag old = previous.getCompound(slot);
            if (stack.equals(old)) continue;
            if (stack.getString("id").equals(old.getString("id"))) {
                CompoundTag options = existing.getCompound(slot).getCompound("tag").copy();
                options.remove("CosmeticVariant");
                options.remove("coint_trail");
                options.merge(stack.getCompound("tag"));
                if (!options.isEmpty()) stack.put("tag", options);
            }
            existing.put(slot, stack);
        }
        player.getPersistentData().put(HubCosmeticLook.ROOT_KEY, existing);
        methods.broadcast().invoke(null, player);
        CompoundTag persisted = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        persisted.putLong(REVISION, revision);
        player.getPersistentData().put(Player.PERSISTED_NBT_TAG, persisted);
    }

    private static List<String> strings(Object value) {
        return ((List<?>) value).stream().map(String.class::cast).toList();
    }

    private static Bindings api() throws ReflectiveOperationException {
        if (api == null) {
            Class<?> open = Class.forName("com.coint.cosmetics.network.S2COpenCosmeticMenuPacket");
            Class<?> cosmetics = Class.forName("com.coint.cosmetics.CosmeticMod");
            Class<?> cosmetic = Class.forName("com.coint.cosmetics.api.Cosmetic");
            Class<?> category = Class.forName("com.coint.cosmetics.api.CosmeticCategory");
            Class<?> palette = Class.forName("com.coint.cosmetics.api.PaletteCosmetic");
            Class<?> variant = Class.forName("com.coint.cosmetics.api.PaletteCosmetic$Variant");
            Class<?> network = Class.forName("com.coint.cosmetics.network.CosmeticNetwork");
            api = new Bindings(open.getMethod("forPlayer", ServerPlayer.class), open.getMethod("allowedMedals"), open.getMethod("usable"),
                    cosmetics.getMethod("getCosmeticById", String.class), cosmetic.getMethod("category"), category.getMethod("id"),
                    palette.getMethod("palette"), palette.getMethod("defaultVariant"), variant.getMethod("id"),
                    network.getMethod("broadcast", ServerPlayer.class));
        }
        return api;
    }

    private record Bindings(Method forPlayer, Method medals, Method usable, Method item, Method category, Method categoryId,
                            Method palette, Method defaultVariant, Method variantId, Method broadcast) {}
}
