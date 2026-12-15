package Crazer.cubeofinterest.cointcoregto;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static Crazer.cubeofinterest.cointcoregto.HubReactorMaterial.*;
import static Crazer.cubeofinterest.cointcoregto.ZenithTier.*;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class ZenithWeightTest {
    private static final String WATER = "fluid@minecraft:water";
    private static final String CAPSULE = "cointcoregto:project/reactor_nucleus";
    private static final UUID TARGET = UUID.randomUUID();

    @Test void perFlightBudgetIncludesPartialBucketsAndExistingSectionLimit() {
        assertEquals(128, LUV.loadLimit(DENSE_IRON, defaultWeight(DENSE_IRON), 0));
        assertEquals(16, LUV.loadLimit(CAPSULE, defaultWeight(CAPSULE), 0));
        assertEquals(1_000_000, LUV.loadLimit(WATER, 1, 0));
        assertEquals(512_000, LUV.loadLimit(WATER, 2, 0));
        assertEquals(0, LUV.loadLimit(DENSE_COPPER, 8, LUV.payload()-7_999));
        assertEquals(1, LUV.loadLimit(WATER, 4, LUV.payload()-7));
        assertEquals(0, LUV.loadLimit(WATER, 4, LUV.payload()+1));
        assertEquals(52_428_800_000_000_000L, mass(DENSE_STEEL, MAX_WEIGHT, HubReactorRules.CAP));
        long previous = 0;
        for (var tier : ZenithTier.values()) {
            assertTrue(tier.payload() > previous);
            assertEquals(tier.items(), tier.loadLimit("minecraft:iron_ingot", 1, 0));
            assertEquals(tier.items(), maxWeight(tier.ordinal()));
            assertEquals(1, tier.loadLimit(DENSE_STEEL, maxWeight(tier.ordinal()), 0));
            assertEquals(1000, tier.loadLimit(WATER, maxWeight(tier.ordinal()), 0));
            assertEquals(tier==MAX?1:0, tier.loadLimit(DENSE_STEEL, MAX_WEIGHT, 0));
            previous = tier.payload();
        }
    }

    private static HubReactorPlan plan(HubReactorMaterial... rows) {
        var base = HubReactorRules.defaults(false);
        var bills = new ArrayList<>(base.bills());
        bills.set(0, List.of(rows));
        return new HubReactorPlan(HubReactorPlan.Site.gui(TARGET, false, false), "n", "e",
                new HubReactorRules(base.values(), bills), null);
    }

    @Test void sharedBudgetBindsEachRateToItsRequirementNotTheActualTagVariant() {
        var metal = new HubReactorMaterial("minecraft:iron_ingot", "forge:ingots/iron", 50000, 50000, 8);
        var water = new HubReactorMaterial(WATER, "", 5000000, 5000000);
        var plan = plan(metal, water);
        var a = new ZenithSeries.Parcel(metal, "test:iron", TARGET, 49000, 4095);
        var b = new ZenithSeries.Parcel(water, WATER, TARGET, 5000000, 8000);
        var order = new ZenithSeries(UUID.randomUUID(), UEV, List.of(a,b));
        assertEquals(UEV.payload(), order.mass());
        assertEquals("", order.weightProblem(plan));
        var over = new ZenithSeries(order.id(), UEV, List.of(a,
                new ZenithSeries.Parcel(water, WATER, TARGET, 5000000, 8001)));
        assertEquals(UEV.payload()+1, over.mass());
        assertFalse(over.weightProblem(plan).isEmpty());
        var changed = new HubReactorMaterial(metal.id(), metal.tag(), 50000, 50000, 9);
        assertFalse(order.weightProblem(plan(changed, water)).isEmpty());
        var owner = UUID.randomUUID();
        var nbt = order.save(owner);
        assertEquals(order, ZenithSeries.load(nbt, owner));
        nbt.getList("Lines",10).getCompound(0).remove("Weight");
        var old = ZenithSeries.load(nbt, owner);
        assertEquals(1, old.parcels().get(0).requirement().weight());
        assertFalse(old.weightProblem(plan).isEmpty());
    }

    @Test void oldBillsRemainReadableAndEditedWeightsDoNotChangeQuantities() {
        var rules = HubReactorRules.defaults(false).forNewSeason(true);
        var serialized = rules.serialize();
        assertTrue(serialized.startsWith("v3:"));
        int header = serialized.indexOf('|');
        String old = "v2:" + serialized.substring(3, header)
                + serialized.substring(header).replaceAll(",[0-9]+(?=[;|]|$)", "");
        assertEquals(rules, HubReactorRules.parse(old));
        assertEquals(List.of(8,8,8,1,1,64), rules.bills().get(0).stream().map(HubReactorMaterial::weight).toList());
        var custom = new HubReactorMaterial(DENSE_IRON, "", 5000, 5000, 1024);
        var changed = plan(custom).rules;
        assertEquals(changed, HubReactorRules.parse(changed.serialize()));
        assertEquals("", HubReactorRules.validateBill("Реактор", List.of(rules.bills().get(0).get(0)),
                List.of(custom), (side,i)->250));
        for (int weight : List.of(-1, 0, maxWeight(-1)+1))
            assertThrows(IllegalArgumentException.class, ()->new HubReactorMaterial(WATER,"",1,1,weight));
    }

    @Test void evenOneLightParcelNeedsItsDeclaredTier() {
        for (var tier: ZenithTier.values()) {
            var row=new HubReactorMaterial(WATER,"",50000,50000,1,tier.ordinal(),tier.ordinal());
            var cargo=List.of(new ZenithSeries.Parcel(row,WATER,TARGET,1,1));
            for (var machine: ZenithTier.values()) {
                if (machine.ordinal()<tier.ordinal())
                    assertThrows(IllegalArgumentException.class,()->new ZenithSeries(UUID.randomUUID(),machine,cargo));
                else assertEquals(1L,new ZenithSeries(UUID.randomUUID(),machine,cargo).mass());
            }
        }
    }

    private static HubReactorPlan twoPhases(HubReactorMaterial second) {
        var base=HubReactorRules.defaults(false);
        var bills=new ArrayList<>(base.bills());
        var rows=new ArrayList<HubReactorMaterial>();
        for (var phase:HubReactorPhase.ALL)
            rows.add(new HubReactorMaterial(phase.component,"",1,1,1,phase.ordinal(),phase.ordinal()));
        rows.add(new HubReactorMaterial(WATER,"",50000,50000,1,0,0));
        rows.add(second);
        bills.set(0,rows);
        return new HubReactorPlan(HubReactorPlan.Site.gui(TARGET,false,false),"n","e",
                new HubReactorRules(base.values(),bills,true),null);
    }

    @Test void storedOrdersKeepDistinctBudgetAndRecheckTierAfterEdits() {
        var owner=UUID.randomUUID();
        var row=new HubReactorMaterial(WATER,"",50000,50000,4,6,UEV.ordinal());
        var order=new ZenithSeries(UUID.randomUUID(),UEV,List.of(new ZenithSeries.Parcel(row,WATER,TARGET,9000,3000)));
        var nbt=order.save(owner);
        var saved=ZenithSeries.load(nbt,owner);
        assertEquals(order,saved);
        assertEquals("",saved.weightProblem(twoPhases(row)));
        var raised=new HubReactorMaterial(WATER,"",50000,50000,4,6,UXV.ordinal());
        assertTrue(saved.weightProblem(twoPhases(raised)).contains("UXV"));
        var moved=new HubReactorMaterial(WATER,"",50000,50000,4,7,UEV.ordinal());
        assertFalse(saved.weightProblem(twoPhases(moved)).isEmpty());
        nbt.getList("Lines",10).getCompound(0).putInt("MinTier",MAX.ordinal());
        assertThrows(IllegalArgumentException.class,()->ZenithSeries.load(nbt,owner));
        var legacy=order.save(owner);
        var line=legacy.getList("Lines",10).getCompound(0);
        line.remove("MinTier");
        line.remove("Phase");
        var old=ZenithSeries.load(legacy,owner);
        assertEquals(-1,old.parcels().get(0).requirement().minTier());
        assertFalse(old.weightProblem(twoPhases(row)).isEmpty());
    }
}
