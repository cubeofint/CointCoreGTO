package Crazer.cubeofinterest.cointcoregto;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import java.util.Map;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import static Crazer.cubeofinterest.cointcoregto.HubArchivePage.*;
import static Crazer.cubeofinterest.cointcoregto.HubArchivePage.Field.*;
import static org.junit.jupiter.api.Assertions.*;

class HubArchiveDataTest {
    @Test void allDefaultsAreValidAndCanBeReset() {
        for (var page:HubArchivePage.values()) {
            assertTrue(page.overrides(page.defaults).isEmpty());
            assertEquals(page.defaults.size(),page.fields.size());
            for (var key:page.fields) assertEquals(page.defaults.get(key),page.text(Map.of(),key));
        }
    }

    @Test void updateIsPerPageAndStaleEditorsCannotOverwriteEachOther() {
        var data=new HubArchiveData();
        var crew=Map.of(TITLE,"Новая вахта",FIRST,"Первая строка\nВторая строка");
        assertTrue(data.update(CREW,Map.of(),crew));
        var published=data.snapshot();
        assertTrue(data.update(HALL,Map.of(),Map.of(HEADER,"Летопись")));
        assertFalse(data.update(CREW,Map.of(),Map.of(TITLE,"Конфликт")));
        assertEquals(crew,data.snapshot().get(CREW));
        assertEquals(Map.of(CREW,crew),published);
        var reloaded=HubArchiveData.load(data.save(new CompoundTag()));
        assertEquals(data.snapshot(),reloaded.snapshot());
        assertTrue(reloaded.update(CREW,crew,Map.of(TITLE,CREW.defaults.get(TITLE),FIRST,crew.get(FIRST))));
        assertEquals(Map.of(FIRST,crew.get(FIRST)),reloaded.snapshot().get(CREW));
        assertTrue(reloaded.update(CREW,reloaded.snapshot().get(CREW),Map.of()));
        assertEquals(Map.of(HALL,Map.of(HEADER,"Летопись")),reloaded.snapshot());
    }

    @Test void damageIsConfinedToOneFieldAndInvalidInputsAreRejected() {
        var root=new CompoundTag();
        var record=new CompoundTag();
        record.putString("TAB","Смена");
        record.putString("FIRST","§k");
        record.putString("REPAIRED","Не та вкладка");
        root.put("CREW",record);
        assertEquals(Map.of(CREW,Map.of(TAB,"Смена")),HubArchiveData.load(root).snapshot());
        assertThrows(IllegalArgumentException.class,()->CREW.overrides(Map.of(REPAIRED,"Нельзя")));
        assertFalse(TITLE.valid("x\ny"));
        assertFalse(FIRST.valid("a\nb\nc\nd"));
        assertFalse(TAB.valid("   "));
        assertFalse(TAB.valid("x".repeat(TAB.limit+1)));
        assertFalse(TAB.valid("текст\u202e"));
        assertFalse(TAB.valid("x\ud800"));
    }

    @Test void conditionalMessagesRespectSeasonState() {
        var late=new HubGuide.Progress(HubGuide.LAUNCH.bit()|HubGuide.REPAIR.bit(),9,false);
        assertEquals(SECOND,REACTOR.second(null));
        assertEquals(SECOND,UMBRA.second(HubGuide.Progress.EMPTY));
        assertEquals(LAUNCHED,REACTOR.second(late));
        assertEquals(REPAIRED,UMBRA.second(late));
        assertEquals(DEMO,UMBRA.second(new HubGuide.Progress(late.mask(),0,true)));
        assertEquals(SECOND,CREW.second(late));
    }

    @Test void requestsAndBroadcastsPreserveLiteralTextAndRejectForeignFields() {
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try {
            var values=Map.of(TAB,"Шов",FIRST,"Диспетчер\n«Горизонт»");
            var req=new HubArchiveNetwork.Request(31,SHIFT,Map.of(),values);
            req.encode(buf);
            assertEquals(req,HubArchiveNetwork.Request.decode(buf));
            var book=new HubArchiveNetwork.Book(31,HubArchiveNetwork.Result.SAVED,true,Map.of(SHIFT,values));
            book.encode(buf);
            assertEquals(book,HubArchiveNetwork.Book.decode(buf));
            new HubArchiveNetwork.Request(32,HALL,Map.of(),values).encode(buf);
            assertThrows(DecoderException.class,()->HubArchiveNetwork.Request.decode(buf));
        } finally { buf.release(); }
    }
}
