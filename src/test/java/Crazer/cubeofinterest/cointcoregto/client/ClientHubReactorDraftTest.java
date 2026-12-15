package Crazer.cubeofinterest.cointcoregto.client;

import org.junit.jupiter.api.Test;
import Crazer.cubeofinterest.cointcoregto.HubReactorRules;
import Crazer.cubeofinterest.cointcoregto.HubReactorChain;
import Crazer.cubeofinterest.cointcoregto.HubReactorMaterial;
import Crazer.cubeofinterest.cointcoregto.HubReactorPhase;

import java.util.ArrayList;

import static Crazer.cubeofinterest.cointcoregto.client.ClientHubReactorDraft.Row.parseWeight;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientHubReactorDraftTest {
    @Test void perTripWeightAcceptsWholeUnits() {
        assertEquals(1,parseWeight("1"));
        assertEquals(8,parseWeight("8"));
        assertEquals(64,parseWeight("64"));
        assertEquals(1024,parseWeight("1024"));
        assertEquals(1048576,parseWeight("1048576"));
    }

    @Test void invalidWeightsCannotBeSavedAsAValidPrefixOrQuantity() {
        for (String invalid:new String[]{"","0","-1","1.5","2,5","1K","1M","1048577","10000000","4294967297"})
            assertEquals(-1,parseWeight(invalid),invalid);
    }

    @Test void phaseEditsPreserveRepeatsInOtherBillsAndShowTierInReview() {
        var saved=HubReactorRules.defaults(false).aurora(false);
        var draft=new ClientHubReactorDraft(saved);
        draft.validate();
        assertEquals(saved,draft.candidate);
        assertTrue(draft.changed.isEmpty());
        var first=ClientHubReactorDraft.Row.select("fluid@minecraft:water","",null,0);
        draft.put(0,null,first);
        int phase=8;
        var added=ClientHubReactorDraft.Row.select(first.id,"",null,phase);
        assertEquals(phase,added.minTier);
        added.inputs[0]="1,5M";
        added.inputs[1]="30K";
        draft.put(0,null,added);
        draft.validate();
        assertNotNull(draft.candidate,draft.invalid);
        assertNotEquals(first.value().ledgerKey(),added.value().ledgerKey());
        assertEquals(1_500_000,added.value().normal());
        assertEquals(30_000,added.value().expert());
        assertTrue(draft.candidate.bill(HubReactorChain.REACTOR).contains(first.value()));
        assertTrue(draft.changed.stream().anyMatch(change->change.detail().contains("Зенит")));
        first.inputs[0]="7K";
        draft.resetPhase(phase,false);
        draft.validate();
        assertNotNull(draft.candidate,draft.invalid);
        assertEquals(7000,first.value().normal());
        assertTrue(draft.candidate.bill(HubReactorChain.REACTOR).contains(first.value()));
        assertEquals(saved.bill(HubReactorChain.REACTOR).size()+1,draft.candidate.bill(HubReactorChain.REACTOR).size());
    }

    @Test void loweringTierCannotLeaveAnOversizedCargoLine() {
        var draft=new ClientHubReactorDraft(HubReactorRules.defaults(true).aurora(true));
        var row=draft.rows(0,8).get(0);
        row.inputs[2]="1048576";
        row.minTier=0;
        draft.validate();
        assertNull(draft.candidate);
        assertTrue(draft.invalid.contains("1024"),draft.invalid);
        row.minTier=8;
        draft.validate();
        assertNotNull(draft.candidate,draft.invalid);
        assertEquals(1048576,row.value().weight());
    }

    @Test void prePhasedDraftRemainsUnchangedUntilSelectingAurora() {
        var saved=HubReactorRules.defaults(true);
        var draft=new ClientHubReactorDraft(saved);
        draft.validate();
        assertEquals(saved,draft.candidate);
        draft.reset(0,true);
        draft.validate();
        assertEquals(saved.aurora(true),draft.candidate);
    }

    @Test void oldPhasedDraftKeepsLegacyKeysAndRequirementsWhenAddingAnotherPhase() {
        var defaults=HubReactorRules.defaults(true);
        var bills=new ArrayList<>(defaults.bills());
        var old=HubReactorPhase.ALL.stream().map(p->new HubReactorMaterial(p.component,"",1,1)).toList();
        bills.set(0,old);
        var saved=new HubReactorRules(defaults.values(),bills,true);
        var draft=new ClientHubReactorDraft(saved);
        draft.validate();
        assertEquals(saved,draft.candidate);
        var extra=ClientHubReactorDraft.Row.select(old.get(0).id(),"",null,8);
        draft.put(0,null,extra);
        draft.validate();
        assertNotNull(draft.candidate,draft.invalid);
        var next=draft.candidate.bill(HubReactorChain.REACTOR);
        assertEquals(old,next.subList(0,old.size()));
        assertNotEquals(old.get(0).ledgerKey(),extra.value().ledgerKey());
        assertEquals(8,extra.value().minTier());
    }
}
