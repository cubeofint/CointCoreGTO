package Crazer.cubeofinterest.cointcoregto.industry;

import java.io.ByteArrayOutputStream;

/** Each piece stays below the C2S custom payload limit, including Forge headers. */
final class StructureUpload {
    static final int CHUNK=24*1024;
    private final String id;
    private final long revision;
    private final int length;
    private final ByteArrayOutputStream data=new ByteArrayOutputStream();

    StructureUpload(String id,long revision,int length) {
        if (length<1 || length>StructureBlueprint.MAX_BYTES)
            throw new IllegalArgumentException("Схема превышает допустимый размер.");
        this.id=id;
        this.revision=revision;
        this.length=length;
    }

    StructureBlueprint append(String machine,long expected,int size,int offset,byte[] part) {
        if (expected!=revision || !id.equals(machine) || size!=length || offset!=data.size() ||
                part.length==0 || part.length!=Math.min(CHUNK,length-offset))
            throw new IllegalArgumentException("Передача прервана. Повтори импорт.");
        data.writeBytes(part);
        return data.size()==length ? StructureBlueprint.parse(data.toByteArray()) : null;
    }
}
