package Crazer.cubeofinterest.cointcoregto;

import io.netty.buffer.Unpooled;
import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.BitSet;

import static Crazer.cubeofinterest.cointcoregto.HubReactorBuildView.*;
import static org.junit.jupiter.api.Assertions.*;

class HubOrbitPowerTest {
    @Test void eachCircuitNeedsBothHalvesOfItsEntireInstalledCourse() {
        for (var shell : new HubReactorShell[]{HubReactorShell.AURORA, HubReactorShell.AURORA_INDUSTRIAL}) {
            var mask=new BitSet();
            for (int phase=1;phase<=9;phase++) {
                int limit=HubReactorPhase.boundary(phase);
                for (int i=0;i<shell.parts.size();i++) {
                    if (shell.parts.get(i).threshold()<=limit) mask.set(i);
                }
                int end=mask.length()-1;
                mask.clear(end);
                assertEquals(phase-1,HubOrbitPower.installed(shell,mask,-1).circuits());
                mask.set(end);
                assertEquals(Math.min(8,phase),HubOrbitPower.installed(shell,mask,-1).circuits());
            }
            assertEquals(new HubOrbitPower(8,13_000),HubOrbitPower.installed(shell,mask,13_000));
            assertEquals(HubOrbitPower.ONLINE,HubOrbitPower.installed(shell,mask,24_000));
            mask.clear(1);
            assertEquals(new HubOrbitPower(0,-1),HubOrbitPower.installed(shell,mask,24_000));
        }
    }

    @Test void unrelatedAndAbsentSitesDoNotDarkenTheStation() {
        assertEquals(HubOrbitPower.OFFLINE,HubOrbitPower.installed(HubReactorShell.CLASSIC,new BitSet(),-1));
        assertEquals(HubOrbitPower.OFFLINE,HubOrbitPower.installed(null,new BitSet(),-1));
    }

    @Test void skyUsesPhysicalProgressEvenWhenAllMaterialsWereDonated() {
        var shell=HubReactorShell.AURORA;
        int n=shell.parts.size();
        var mask=new BitSet();
        var supplies=new Supplies(10,0);
        var waiting=new HubReactorBuildView(shell.layout,Phase.WAITING,false,0,10000,10000,n,mask,IDLE,supplies,supplies);
        assertEquals(new HubOrbitPower(0,-1),HubOrbitPower.orbit(waiting,null));
        mask.set(0,n);
        var ready=new HubReactorBuildView(shell.layout,Phase.ASSEMBLED,false,0,10000,10000,n,mask,IDLE,supplies,supplies);
        assertEquals(new HubOrbitPower(8,-1),HubOrbitPower.orbit(ready,null));
        var finished=new HubReactorBuildView(shell.layout,Phase.ONLINE,false,0,10000,10000,n,mask,IDLE,supplies,supplies);
        assertEquals(HubOrbitPower.ONLINE,HubOrbitPower.orbit(finished,null));
    }

    @Test void compactSyncRejectsTruncationTrailingDataAndImpossibleLaunches() {
        var buf=new FriendlyByteBuf(Unpooled.buffer());
        try {
            for (var value : new HubOrbitPower[]{HubOrbitPower.OFFLINE,new HubOrbitPower(0,-1),
                    new HubOrbitPower(8,23999),HubOrbitPower.ONLINE}) {
                value.encode(buf);
                assertEquals(3,buf.readableBytes());
                assertEquals(value,HubOrbitPower.decode(buf));
            }
            buf.writeByte(3);
            assertThrows(DecoderException.class,()->HubOrbitPower.decode(buf));
            buf.writeShort(500);
            assertThrows(DecoderException.class,()->HubOrbitPower.decode(buf));
            buf.clear().writeInt(0);
            assertThrows(DecoderException.class,()->HubOrbitPower.decode(buf));
            assertThrows(IllegalArgumentException.class,()->new HubOrbitPower(9,0));
            assertThrows(IllegalArgumentException.class,()->new HubOrbitPower(8,24_000));
        } finally { buf.release(); }
    }
}
