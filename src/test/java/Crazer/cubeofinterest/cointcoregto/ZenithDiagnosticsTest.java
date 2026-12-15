package Crazer.cubeofinterest.cointcoregto;

import org.junit.jupiter.api.Test;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import static Crazer.cubeofinterest.cointcoregto.HubReactorZenith.MAX_PORTS;
import static Crazer.cubeofinterest.cointcoregto.HubReactorZenith.Status.*;
import static org.junit.jupiter.api.Assertions.*;

class ZenithDiagnosticsTest {
    @Test void registrationIsScopedToServerAndOwnerAndSurvivesAChangeOfOwner() {
        var index=new ZenithDiagnostics.Directory<Object,String>();
        Object first=new Object(),second=new Object();
        UUID me=UUID.randomUUID(),other=UUID.randomUUID();
        index.add(first,null,"unplaced");
        index.add(first,me,"old");
        index.add(first,me,"old");
        index.add(first,other,"private");
        index.add(second,me,"different world");
        assertEquals(List.of("old"),index.select(first,me,d->true,Comparator.naturalOrder()).entries());
        index.remove(first,me,"old");
        index.remove(first,me,"old");
        index.add(first,other,"old");
        assertEquals(0,index.select(first,me,d->true,Comparator.naturalOrder()).total());
        assertEquals(List.of("old","private"),index.select(first,other,d->true,Comparator.naturalOrder()).entries());
        assertEquals(1,index.select(second,me,d->true,Comparator.naturalOrder()).total());
    }

    @Test void skipsStaleReferencesBeforeRankingAndLimitsInspections() {
        var index=new ZenithDiagnostics.Directory<Object,Integer>();
        Object server=new Object();
        UUID owner=UUID.randomUUID();
        for (int i=39;i>=0;i--) index.add(server,owner,i);
        var selected=index.select(server,owner,i->i>=3,Comparator.naturalOrder());
        assertEquals(37,selected.total());
        assertEquals(IntStream.range(3,3+MAX_PORTS).boxed().toList(),selected.entries());
    }

    @Test void distinguishesQuotaFromAnObsoleteProjectOrALackOfStock() {
        assertTrue(ZenithDiagnostics.closed(true,true,true).reason().contains("команды"));
        assertTrue(ZenithDiagnostics.closed(false,true,true).reason().contains("00:00 МСК"));
        assertTrue(ZenithDiagnostics.closed(false,false,true).reason().contains("Цель"));
        assertTrue(ZenithDiagnostics.closed(false,false,false).reason().contains("Проект"));
        assertEquals(BLOCKED,ZenithDiagnostics.closed(false,true,false).status());
        assertTrue(ZenithDiagnostics.waitingFor(true,false).reason().contains("энергии"));
        assertTrue(ZenithDiagnostics.waitingFor(false,true).reason().contains("нет нужного груза"));
        assertTrue(ZenithDiagnostics.waitingFor(true,true).reason().contains("доступ"));
        assertEquals(WAITING,ZenithDiagnostics.waitingFor(true,true).status());
        assertEquals(180,new ZenithDiagnostics.Advice(PAUSED,"а".repeat(220)).reason().length());
    }
}
