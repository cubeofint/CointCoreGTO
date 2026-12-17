package Crazer.cubeofinterest.cointcoregto;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.*;

import static Crazer.cubeofinterest.cointcoregto.HubHorizon.*;
import static Crazer.cubeofinterest.cointcoregto.HubReactorChain.REACTOR;
import static org.junit.jupiter.api.Assertions.*;

class HubHorizonTest {
    private final UUID me=UUID.randomUUID(), other=UUID.randomUUID(), run=UUID.randomUUID();
    private final BitSet installed=new BitSet();
    private final HubHorizonArchive archive=new HubHorizonArchive();

    private HubHorizonArchive.Roll roll() {
        var rules=HubReactorRules.defaults(false).aurora(false).withResonance(false,0);
        var bill=rules.bill(REACTOR);
        var scores=new HubReactorScores(rules,REACTOR);
        scores.firstShipment="Pilot";
        UUID team=UUID.randomUUID();
        scores.add(me,new HubReactorPlan.Author("Pilot",team,"Builders"),0,0,bill.get(0).goal(0),100);
        scores.add(other,new HubReactorPlan.Author("Crew",team,"Builders"),1,0,bill.get(0).goal(1),200);
        for (int i=0;i<bill.size();i++) if (bill.get(i).resonance()) scores.crystals(me,i,3);
        return scores.finish().roll();
    }

    @Test void archivesOnlyCompletedSeasonsAndNeverLeaksOtherPersonalPages() {
        var l=archive.observe(run,installed,0,10);
        l.roll=roll();
        archive.seal(l);
        assertTrue(archive.view(me,null,0).seasons().isEmpty());
        installed.set(0);
        archive.observe(run,installed,0,20);
        installed.set(0,HubReactorAurora.preview().size());
        archive.observe(run,installed,8,30);
        archive.seal(l);
        assertTrue(archive.view(me,null,0).seasons().isEmpty());
        l.last="Crew";
        archive.observe(run,installed,9,40);
        archive.seal(l);
        var saved=HubHorizonArchive.load(archive.save(new CompoundTag()));
        var current=saved.observe(UUID.randomUUID(),new BitSet(),0,50);
        var view=saved.view(me,current,0);
        assertEquals(0,view.unlocked());
        assertEquals(2,view.seasons().size());
        var old=view.seasons().get(1);
        assertEquals(run,old.run());
        assertEquals(2,old.teams().size());
        assertEquals(2,old.engineers().size());
        assertEquals("Pilot",old.first());
        assertEquals("Crew",old.last());
        assertEquals(27,old.mine().crystals());
        assertEquals(1,old.mine().deliveries());
        assertEquals(0,old.mine().expert());
        assertEquals(new Period(20,30),old.dates().get(0));
        assertEquals(new Period(30,40),old.dates().get(8));
        assertEquals(0,saved.view(other,null,0).seasons().get(0).mine().crystals());
        assertEquals(EMPTY,saved.view(UUID.randomUUID(),null,0).seasons().get(0).mine());
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        view.encode(buf);
        assertEquals(view,View.decode(buf));
        assertEquals(0,buf.readableBytes());
        buf.release();
    }

    @Test void keepsFounderAndRecentSeasonsWithoutOverwritingOrDuplicatingTheLiveOne() {
        var roll=roll();
        installed.set(0,HubReactorAurora.preview().size());
        for (int i=0;i<12;i++) {
            var l=archive.observe(new UUID(0,i),installed,9,1000+i);
            l.roll=roll;
            archive.seal(l);
        }
        var copy=HubHorizonArchive.load(archive.save(new CompoundTag()));
        var active=copy.observe(new UUID(0,11),installed,9,9999);
        var pages=copy.view(me,active,9).seasons();
        assertEquals(HISTORY,pages.size());
        assertEquals(HISTORY,pages.stream().map(Season::run).distinct().count());
        assertEquals(new UUID(0,11),pages.get(0).run());
        assertEquals(new UUID(0,0),pages.get(HISTORY-1).run());
        assertEquals(12,copy.save(new CompoundTag()).getList("Seasons",10).size());
    }

    @Test void noBackdatingOrDoubleRecordingAfterRestartOrRepair() {
        var parts=HubReactorAurora.preview();
        for (int i=0;i<parts.size();i++) if (parts.get(i).threshold()<=HubReactorPhase.boundary(1)) installed.set(i);
        var l=archive.observe(run,installed,1,100);
        assertEquals(0,l.starts[0]);
        assertEquals(0,l.ends[0]);
        installed.set(installed.length());
        archive.observe(run,installed,1,200);
        var saved=HubHorizonArchive.load(archive.save(new CompoundTag()));
        l=saved.observe(run,installed,2,300);
        saved.observe(run,new BitSet(),0,400);
        saved.observe(run,installed,2,500);
        assertEquals(200,l.starts[1]);
        assertEquals(300,l.ends[1]);
        assertEquals(0,l.ends[0]);
        assertEquals(2,saved.view(other,l,2).unlocked());
        assertEquals(0,saved.view(other,null,0).unlocked());
    }

    @Test void everyPhaseUsesPhysicalThresholdsEvenOnOneSidedDeliveries() {
        var parts=HubReactorAurora.preview();
        for (int i=0;i<9;i++) {
            int before=HubReactorPhase.boundary(i),after=HubReactorPhase.boundary(i+1);
            int k=0;
            while (parts.get(k).threshold()<=before) k++;
            assertTrue(parts.get(k).threshold()<=after);
            var lone=new BitSet();
            lone.set(k);
            assertEquals(1<<i,HubHorizonArchive.started(lone));
            installed.set(k);
            assertEquals((2<<i)-1,HubHorizonArchive.started(installed));
        }
    }

    @Test void projectionSnapshotIsIndependentAndCompatibleWithBothPalettes() {
        var parts=HubReactorAurora.preview();
        var industrial=HubReactorShell.AURORA_INDUSTRIAL.parts;
        assertEquals(parts.size(),industrial.size());
        for (int i=0;i<parts.size();i++) {
            var a=parts.get(i); var b=industrial.get(i);
            assertTrue(a.x()==b.x() && a.y()==b.y() && a.z()==b.z() && a.threshold()==b.threshold());
        }
        for (var shell:List.of(HubReactorShell.AURORA,HubReactorShell.AURORA_INDUSTRIAL)) {
            installed.set(1);
            installed.set(parts.size()-1);
            var p=new Projection(new BlockPos(100,112,-50),3,shell.layout,installed);
            installed.clear();
            assertEquals(2,p.installed().cardinality());
            var b=new FriendlyByteBuf(Unpooled.buffer());
            p.encode(b);
            assertEquals(p,Projection.decode(b));
            assertEquals(0,b.readableBytes());
            b.release();
        }
    }

    @Test void malformedPacketsAndOtherShellsAreRejected() {
        assertThrows(DecoderException.class,()->new Projection(BlockPos.ZERO,0,HubReactorShell.CLASSIC.layout,installed));
        installed.set(HubReactorAurora.preview().size());
        assertThrows(DecoderException.class,()->new Projection(BlockPos.ZERO,0,HubReactorShell.AURORA.layout,installed));
        assertThrows(DecoderException.class,()->new View(10,false,List.of()));
        var b=new FriendlyByteBuf(Unpooled.buffer());
        b.writeByte(0).writeBoolean(false);
        b.writeVarInt(20000);
        assertThrows(DecoderException.class,()->View.decode(b));
        b.release();
    }
}
