package Crazer.cubeofinterest.cointcoregto;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.TagParser;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

import java.util.regex.Pattern;

public final class HubCosmeticLook {
    static final int MAX_LENGTH = 4096;
    static final String EMPTY = "{}";
    private static final String ROOT_KEY = "coint_cosmetics";
    private static final Pattern SLOT = Pattern.compile("[a-z0-9_]{1,32}");
    private static final Pattern VARIANT = Pattern.compile("[a-z0-9_.-]{1,32}");

    private HubCosmeticLook() {}

    static String capture(ServerPlayer player) {
        return sanitize(player.getPersistentData().getCompound(ROOT_KEY)).toString();
    }

    public static CompoundTag decode(String encoded) {
        if (encoded.length() > MAX_LENGTH) return new CompoundTag();
        try {
            return sanitize(TagParser.parseTag(encoded));
        } catch (CommandSyntaxException invalid) {
            return new CompoundTag();
        }
    }

    static CompoundTag sanitize(CompoundTag worn) {
        CompoundTag result = new CompoundTag();
        for (String slot : worn.getAllKeys()) {
            if (!SLOT.matcher(slot).matches() || !worn.contains(slot, Tag.TAG_COMPOUND)) continue;
            CompoundTag stack = worn.getCompound(slot);
            String item = stack.getString("id");
            if (item.length() > 96 || !item.startsWith("coint_cosmetics:") || ResourceLocation.tryParse(item) == null
                    || stack.getByte("Count") <= 0) continue;
            CompoundTag appearance = new CompoundTag();
            appearance.putString("id", item);
            appearance.putByte("Count", (byte) 1);
            CompoundTag original = stack.getCompound("tag");
            CompoundTag options = new CompoundTag();
            String variant = original.getString("CosmeticVariant");
            if (VARIANT.matcher(variant).matches()) options.putString("CosmeticVariant", variant);
            if (original.contains("coint_trail", Tag.TAG_BYTE)) options.putBoolean("coint_trail", original.getBoolean("coint_trail"));
            if (!options.isEmpty()) appearance.put("tag", options);
            result.put(slot, appearance);
        }
        return result.toString().length() > MAX_LENGTH ? new CompoundTag() : result;
    }
}
