package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorChain;
import Crazer.cubeofinterest.cointcoregto.HubReactorExpedition;
import Crazer.cubeofinterest.cointcoregto.HubReactorMaterial;
import Crazer.cubeofinterest.cointcoregto.HubReactorPhase;
import Crazer.cubeofinterest.cointcoregto.HubReactorRules;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.HubReactorRules.*;

final class ClientHubReactorDraft {
    static final class Row {
        final String id,tag;
        final int phase;
        final boolean legacy;
        int minTier;
        String name;
        ItemStack icon;
        static final int WEIGHT=2;
        final String[] inputs;
        Row(HubReactorMaterial mat) {
            this(mat.id(),mat.tag(),new String[]{""+mat.normal(),""+mat.expert(),""+mat.weight()},
                    mat.phase().ordinal(),mat.minTier(),mat.phaseIndex()<0);
        }
        static Row select(String id,String tag,Row previous,int phase) {
            String[] values=previous==null?new String[]{"1","1",""}:previous.inputs.clone();
            if (previous==null || !id.equals(previous.id)) values[WEIGHT]=Integer.toString(HubReactorMaterial.defaultWeight(id));
            boolean retain=previous!=null && previous.id.equals(id);
            int tier=previous!=null && (previous.minTier>=0 || retain)?previous.minTier:phase;
            return new Row(id,tag,values,phase,tier,retain?previous.legacy:phase<0);
        }
        private Row(String id,String tag,String[] inputs,int phase,int minTier,boolean legacy) {
            this.id=id;
            this.tag=tag;
            this.phase=phase;
            this.minTier=minTier;
            this.legacy=legacy;
            this.inputs=inputs;
            this.name=id;
        }
        void resolve() {
            if (icon!=null) return;
            icon=ClientHubReactorCatalog.icon(id);
            name=ClientHubReactorCatalog.name(new HubReactorMaterial(id,tag,1,1),icon);
        }
        HubReactorMaterial value() {
            return new HubReactorMaterial(id,tag,amount(0),amount(1),amount(WEIGHT),minTier<0?-1:phase,minTier);
        }
        int maxWeight() { return HubReactorMaterial.maxWeight(minTier); }
        static String tierLabel(int tier) { return tier<0?"—":HubReactorPhase.ALL.get(tier).tier; }
        static int parseWeight(String input) {
            if (input.isEmpty()) return -1;
            int value=0;
            for (int i=0;i<input.length();i++) {
                char digit=input.charAt(i);
                if (digit<'0' || digit>'9') return -1;
                value=value*10+(digit-'0');
                if (value>HubReactorMaterial.MAX_WEIGHT) return -1;
            }
            return value>0?value:-1;
        }
        int amount(int side) {
            if (side==WEIGHT) return parseWeight(inputs[side]);
            try { return HubReactorMaterial.quantity(inputs[side]); }
            catch (IllegalArgumentException ex) { return -1; }
        }
        String weightUnit() { return HubReactorMaterial.liquid(id)?"за 1 000 мБ":"за 1 шт."; }
        boolean resonance() { return HubReactorMaterial.RESONANCE.equals(id); }
        String info() { return resonance() ? "Кристаллы Умбры · Общая цель в хабе"
                : name+"\n"+HubReactorMaterial.registryId(id)+(tag.isEmpty()?"":"\n#"+tag); }
    }

    record Change(String title,String detail,boolean remove) {}
    // Keep the original page numbers and saved rule indices even when routes are hidden.
    static final int SETTINGS_PAGE=9;
    final int settingsColumns=HubReactorExpedition.enabled()?2:1;
    final String[] draft=new String[FIELDS.size()];
    final List<Change> changed=new ArrayList<>();
    final List<List<Row>> lists=new ArrayList<>();
    HubReactorRules candidate;
    String invalid="";
    private final HubReactorRules saved;
    boolean phased;

    ClientHubReactorDraft(HubReactorRules saved) {
        this.saved=saved;
        phased=saved.phased();
        for (int i=POWER;i<draft.length;i++) if (visibleField(i)) draft[i]=saved.values().get(i).toString();
        int sections=HubReactorExpedition.enabled()?saved.bills().size():HubReactorChain.ALL.size();
        if (HubReactorChain.reactorOnly()) sections=1;
        for (int i=0;i<sections;i++) lists.add(copy(saved.bills().get(i)));
    }
    private boolean visibleField(int i) { return (i-POWER)%6<3*settingsColumns; }
    private static List<Row> copy(List<HubReactorMaterial> bill) {
        var list=new ArrayList<Row>();
        for (var mat:bill) list.add(new Row(mat));
        return list;
    }
    void reset(int page,boolean demo) {
        if (page<SETTINGS_PAGE) {
            if (page>=lists.size()) return;
            var rules = defaults(demo);
            if (page==0 && HubReactorChain.reactorOnly()) {
                rules=rules.aurora(demo);
                if (lists.get(0).stream().anyMatch(Row::resonance)) rules=rules.withResonance(demo,0);
                phased=true;
            }
            lists.set(page,copy(rules.bills().get(page)));
        } else {
            int start=POWER+(page-SETTINGS_PAGE)*6;
            for (int i=start;i<start+3*settingsColumns;i++)
                draft[i]=Integer.toString(FIELDS.get(i).initial(demo));
        }
    }
    // Keep saved order intact, including old v4 manifests with interleaved phases.
    List<Row> rows(int section,int phase) {
        var all=lists.get(section);
        if (phase<0) return all;
        return all.stream().filter(r->r.phase==phase).toList();
    }
    void put(int section,Row original,Row replacement) {
        var all=lists.get(section);
        if (original!=null) all.set(all.indexOf(original),replacement);
        else {
            int at=all.size();
            if (phased && section==0) {
                while (at>0 && all.get(at-1).phase>replacement.phase) at--;
            }
            all.add(at,replacement);
        }
    }
    void resetPhase(int phase,boolean demo) {
        var rows=lists.get(0);
        int start=0;
        while (start<rows.size() && rows.get(start).phase!=phase) start++;
        boolean shared=rows.stream().anyMatch(r->r.phase==phase && r.resonance());
        rows.removeIf(r->r.phase==phase);
        var defaults=defaults(demo).aurora(demo);
        if (shared) defaults=defaults.withResonance(demo,phase);
        for (var m:defaults.bill(HubReactorChain.REACTOR))
            if (m.phase().ordinal()==phase) rows.add(start++,new Row(m));
    }
    private boolean matches(int section,Row row,HubReactorMaterial mat) {
        return row.id.equals(mat.id()) && (section!=0 || !phased || row.phase==mat.phase().ordinal());
    }
    HubReactorMaterial original(int section,Row row) {
        for (var savedRow:saved.bills().get(section)) if (matches(section,row,savedRow)) return savedRow;
        return null;
    }
    static String section(int id) {
        if (id<6) return HubReactorChain.ALL.get(id).title;
        if (id<SETTINGS_PAGE) return HubReactorExpedition.ROUTES.get(id-6).title;
        return id==9 ? "Бонусы" : id==10?"Таймеры":"Управление";
    }
    private String title(int page,int phase) {
        return (page==0 && phased ? HubReactorPhase.ALL.get(phase).tier : section(page))+"  ·  ";
    }
    private static String targets(HubReactorMaterial r) { return r.resonance()?"Хаб · "+r.normal():r.normal()+" / "+r.expert(); }

    void validate() {
        changed.clear();
        if (phased!=saved.phased()) changed.add(new Change("Реактор «Аврора»", "9 этапов · LuV — MAX", false));
        candidate=null;
        invalid="";
        var numbers=new ArrayList<>(saved.values());
        for (int i=POWER;i<draft.length;i++) {
            if (!visibleField(i)) continue;
            int value=draft[i].isEmpty()?-1:Integer.parseInt(draft[i]);
            numbers.set(i,value);
            if (value!=saved.values().get(i)) {
                String unit=i<TIMES?"%":" с";
                changed.add(new Change(((i-POWER)%6<3?"Реактор":"Экспедиции")+"  ·  "+FIELDS.get(i).label(),
                        saved.values().get(i)+unit+"  →  "+draft[i]+unit,false));
            }
        }
        // Untouched route supplies and their bonus/timing fields pass through as received.
        var bills=new ArrayList<>(saved.bills());
        for (int section=0;section<lists.size();section++) {
            var rows=lists.get(section);
            var proposed=new ArrayList<HubReactorMaterial>();
            int current=section;
            for (var old:saved.bills().get(section)) if (rows.stream().noneMatch(r->matches(current,r,old)))
                changed.add(new Change(title(section,old.phase().ordinal())+old.label(),"Удалить",true));
            for (var row:rows) {
                String title=title(section,row.phase);
                if (row.amount(Row.WEIGHT)<1 || row.amount(Row.WEIGHT)>row.maxWeight()) {
                    if (invalid.isEmpty()) invalid=title+"вес от 1 до "+row.maxWeight();
                    changed.add(new Change(title+row.name,"Вес",false));
                    continue;
                }
                try {
                    var r=row.value();
                    var old=original(section,row);
                    proposed.add(r);
                    if (old==null || !old.equals(r)) {
                        if (old==null || old.normal()!=r.normal() || old.expert()!=r.expert())
                            changed.add(new Change(title+row.name,(old==null?"Добавить   ":targets(old)+"  →  ")+targets(r),false));
                        if (old==null || old.weight()!=r.weight())
                            changed.add(new Change(title+row.name,"Вес "+(old==null?"":old.weight()+" → ")+r.weight()+" "+row.weightUnit(),false));
                        if (r.minTier()>=0 && (old==null || old.minTier()!=r.minTier()))
                            changed.add(new Change(title+row.name,"«Зенит» "+(old==null?"":Row.tierLabel(old.minTier())+" → ")+Row.tierLabel(r.minTier()),false));
                        if (!r.tag().equals(old==null?"":old.tag()))
                            changed.add(new Change(title+row.name,r.tag().isEmpty()?"Убрать тег":"#"+r.tag(),false));
                    }
                } catch (IllegalArgumentException ex) {
                    if (invalid.isEmpty()) invalid=title+ex.getMessage();
                    changed.add(new Change(title+row.name,ex.getMessage(),false));
                }
            }
            bills.set(section,proposed);
        }
        if (!invalid.isEmpty()) return;
        try { candidate=new HubReactorRules(numbers,bills,phased); }
        catch (IllegalArgumentException ex) { invalid=ex.getMessage(); }
    }
}
