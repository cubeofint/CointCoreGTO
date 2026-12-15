package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.ProjectContent;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.FilePackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.AddPackFindersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Resource models exist before the first atlas bake; custom PNGs need no separate resource pack. */
@Mod.EventBusSubscriber(modid=ProjectContent.MOD,bus=Mod.EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class ProjectItemPack {
    private static Path archive;

    @SubscribeEvent public static void addPack(AddPackFindersEvent event) {
        if (event.getPackType()!=PackType.CLIENT_RESOURCES || ProjectContent.definitions().isEmpty()) return;
        try {
            if (archive==null) archive=generate();
            String id="cointcoregto:project_items";
            Pack.ResourcesSupplier source=name->new FilePackResources(name,archive.toFile(),true);
            var info=Pack.readPackInfo(id,source);
            if (info==null) throw new IOException("Missing project pack metadata");
            var pack=Pack.create(id,Component.literal("COINT: Мировые проекты"),true,source,
                    new Pack.Info(info.description(),info.dataFormat(),info.resourceFormat(),info.requestedFeatures(),true),
                    PackType.CLIENT_RESOURCES,Pack.Position.BOTTOM,true,PackSource.BUILT_IN);
            event.addRepositorySource(output->output.accept(pack));
        } catch (IOException error) { throw new IllegalStateException("Cannot prepare project item assets",error); }
    }

    private static Path generate() throws IOException {
        var path=Files.createTempFile("coint-project-items-",".zip");
        path.toFile().deleteOnExit();
        try (var zip=new ZipOutputStream(Files.newOutputStream(path))) {
            put(zip,"pack.mcmeta","{\"pack\":{\"description\":\"COINT Projects\",\"pack_format\":15}}".getBytes(StandardCharsets.UTF_8));
            for (var item:ProjectContent.definitions()) {
                String sprite="minecraft:item/amethyst_shard";
                try {
                    byte[] png=readTexture(item.texture());
                    put(zip,"assets/cointcoregto/textures/item/"+item.path()+".png",png);
                    sprite="cointcoregto:item/"+item.path();
                } catch (IOException | RuntimeException bad) {
                    org.apache.logging.log4j.LogManager.getLogger("CointCoreGTO:ProjectItems")
                            .warn("Invalid or missing {}, using fallback icon",item.texture(),bad);
                }
                String model="{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\""+sprite+"\"}}";
                put(zip,"assets/cointcoregto/models/item/"+item.path()+".json",model.getBytes(StandardCharsets.UTF_8));
            }
        }
        return path;
    }

    private static byte[] readTexture(Path file) throws IOException {
        if (Files.isSymbolicLink(file) || !Files.isRegularFile(file) || Files.size(file)>1048576)
            throw new IOException("Expected a PNG up to 1 MiB");
        byte[] png=Files.readAllBytes(file);
        var header=ByteBuffer.wrap(png);
        if (png.length<33 || header.getLong()!=0x89504e470d0a1a0aL || header.getInt()!=13 || header.getInt()!=0x49484452)
            throw new IOException("Invalid PNG header");
        int size=header.getInt();
        if (size!=header.getInt() || size<16 || size>256 || Integer.bitCount(size)!=1)
            throw new IOException("Expected square 16, 32, 64, 128 or 256 px texture");
        try (var image=NativeImage.read(png)) {
            if (image.getWidth()!=size || image.getHeight()!=size) throw new IOException("Invalid sprite");
        }
        return png;
    }
    private static void put(ZipOutputStream zip,String path,byte[] bytes) throws IOException {
        zip.putNextEntry(new ZipEntry(path));
        zip.write(bytes);
        zip.closeEntry();
    }
}
