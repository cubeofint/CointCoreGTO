package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.CointCoreGTO;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.FilePackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;

import java.nio.file.Files;
import java.nio.file.Path;

@Mod.EventBusSubscriber(modid = CointCoreGTO.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientAssetPack {
    private static final String PACK_ID = CointCoreGTO.MODID + ":assets";

    private ClientAssetPack() {}

    @SubscribeEvent
    public static void addPack(AddPackFindersEvent event) {
        if (event.getPackType() != PackType.CLIENT_RESOURCES) return;

        Path archive = ModList.get().getModFileById(CointCoreGTO.MODID).getFile().getFilePath();
        if (!Files.isRegularFile(archive)) return;

        // Read the release JAR directly so assets are available independently of Forge's combined mod_resources pack.
        Pack.ResourcesSupplier resources = id -> new FilePackResources(id, archive.toFile(), true);
        Pack.Info metadata = Pack.readPackInfo(PACK_ID, resources);
        if (metadata == null) return;
        Pack.Info hidden = new Pack.Info(metadata.description(), metadata.dataFormat(), metadata.resourceFormat(),
                metadata.requestedFeatures(), true);
        Pack pack = Pack.create(PACK_ID, Component.literal("CointCoreGTO"), true, resources, hidden,
                PackType.CLIENT_RESOURCES, Pack.Position.BOTTOM, true, PackSource.BUILT_IN);
        event.addRepositorySource(output -> output.accept(pack));
    }
}
