package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.invview.InvViewCuriosBridge;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.zip.GZIPInputStream;

public final class HubInvViewSnapshot {
    private HubInvViewSnapshot() {}

    static byte[] capture(ServerPlayer target) throws IOException {
        CompoundTag snapshot = new CompoundTag();
        ListTag main = new ListTag();
        var inventory = target.getInventory();
        for (int i = 9; i < 36; i++) main.add(slot(inventory.getItem(i), ""));
        for (int i = 0; i < 9; i++) main.add(slot(inventory.getItem(i), ""));
        for (int i = 39; i >= 36; i--) main.add(slot(inventory.getItem(i), ""));
        main.add(slot(inventory.getItem(40), ""));
        snapshot.put("Main", main);

        ListTag ender = new ListTag();
        var chest = target.getEnderChestInventory();
        for (int i = 0; i < chest.getContainerSize(); i++) ender.add(slot(chest.getItem(i), ""));
        snapshot.put("Ender", ender);

        ListTag curios = new ListTag();
        for (var ref : InvViewCuriosBridge.collect(target)) {
            curios.add(slot(ref.handler().getStackInSlot(ref.index()), ref.label()));
        }
        snapshot.put("Curios", curios);
        return encode(snapshot);
    }

    static byte[] encode(CompoundTag snapshot) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        NbtIo.writeCompressed(snapshot, bytes);
        return bytes.toByteArray();
    }

    private static CompoundTag slot(ItemStack stack, String label) {
        CompoundTag value = new CompoundTag();
        if (!stack.isEmpty()) {
            value.put("Item", stack.save(new CompoundTag()));
            value.putString("Name", truncate(stack.getHoverName().getString(), 160));
            value.putInt("Count", stack.getCount());
        }
        if (!label.isEmpty()) value.putString("Label", truncate(label, 100));
        return value;
    }

    private static String truncate(String value, int limit) {
        return value.length() > limit ? value.substring(0, limit) : value;
    }

    public static CompoundTag decode(byte[] snapshot) throws IOException {
        if (snapshot.length > HubInvViewNetwork.MAX_DATA) throw new IOException("Inventory snapshot exceeds wire limit");
        try (var input = new DataInputStream(new GZIPInputStream(new ByteArrayInputStream(snapshot)))) {
            return NbtIo.read(input, new NbtAccounter(2 * 1024 * 1024L));
        }
    }
}
