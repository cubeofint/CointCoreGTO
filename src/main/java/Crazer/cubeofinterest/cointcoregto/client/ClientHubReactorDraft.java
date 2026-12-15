package Crazer.cubeofinterest.cointcoregto.client;

import Crazer.cubeofinterest.cointcoregto.HubReactorChain;
import Crazer.cubeofinterest.cointcoregto.HubReactorExpedition;
import Crazer.cubeofinterest.cointcoregto.HubReactorMaterial;
import Crazer.cubeofinterest.cointcoregto.HubReactorRules;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.HubReactorRules.*;

final class ClientHubReactorDraft {
    static final class Row {
        final String id,tag,name;
        final ItemStack icon;
        static final int WEIGHT=2;
        final String[] inputs;
        Row(HubReactorMaterial mat) {
            this(mat.id(),mat.tag(),new String[]{""+mat.normal(),""+mat.expert(),""+mat.weight()});
        }
        static Row select(String id,String tag,Row previous) {
            String[] values=previous==null?new String[]{"1","1",""}:previous.inputs.clone();
            if (previous==null || !id.equals(previous.id)) values[WEIGHT]=Integer.toString(HubReactorMaterial.defaultWeight(id));
            return new Row(id,tag,values);
        }
        private Row(String id,String tag,String[] inputs) {
            this.id=id;
            this.tag=tag;
            icon=ClientHubReactorCatalog.icon(id);
            name=ClientHubReactorCatalog.name(new HubReactorMaterial(id,tag,1,1),icon);
            this.inputs=inputs;
        }
        HubReactorMaterial value() {
            return new HubReactorMaterial(id,tag,amount(0),amount(1),amount(WEIGHT));
        }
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
        String info() { return name+"\n"+HubReactorMaterial.registryId(id)+(tag.isEmpty()?"":"\n#"+tag); }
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
                phased=true;
            }
            lists.set(page,copy(rules.bills().get(page)));
        } else {
            int start=POWER+(page-SETTINGS_PAGE)*6;
            for (int i=start;i<start+3*settingsColumns;i++)
                draft[i]=Integer.toString(FIELDS.get(i).initial(demo));
        }
    }
    HubReactorMaterial original(int section,String id) {
        for (var row:saved.bills().get(section)) if (row.id().equals(id)) return row;
        return null;
    }
    private static String targets(HubReactorMaterial r) { return r.normal()+" / "+r.expert(); }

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
            String title=ClientHubReactorAdmin.section(section)+"  ·  ";
            var rows=lists.get(section);
            var proposed=new ArrayList<HubReactorMaterial>();
            for (var old:saved.bills().get(section)) if (rows.stream().noneMatch(r->r.id.equals(old.id())))
                changed.add(new Change(title+old.id(),"Удалить",true));
            for (var row:rows) {
                if (row.amount(Row.WEIGHT)<1) {
                    if (invalid.isEmpty()) invalid=title+"вес от 1 до "+HubReactorMaterial.MAX_WEIGHT;
                    changed.add(new Change(title+row.name,"Вес",false));
                    continue;
                }
                try {
                    var r=row.value();
                    var old=original(section,r.id());
                    proposed.add(r);
                    if (old==null || !old.equals(r)) {
                        if (old==null || old.normal()!=r.normal() || old.expert()!=r.expert())
                            changed.add(new Change(title+row.name,(old==null?"Добавить   ":targets(old)+"  →  ")+targets(r),false));
                        if (old==null || old.weight()!=r.weight())
                            changed.add(new Change(title+row.name,"Вес "+(old==null?"":old.weight()+" → ")+r.weight()+" "+row.weightUnit(),false));
                        if (!r.tag().equals(old==null?"":old.tag()))
                            changed.add(new Change(title+row.name,r.tag().isEmpty()?"Убрать тег":"#"+r.tag(),false));
                    }
                } catch (IllegalArgumentException ex) {
                    if (invalid.isEmpty()) invalid=title+"количество от 1 до 50M";
                    changed.add(new Change(title+row.name,"Количество",false));
                }
            }
            bills.set(section,proposed);
        }
        if (!invalid.isEmpty()) return;
        try { candidate=new HubReactorRules(numbers,bills,phased); }
        catch (IllegalArgumentException ex) { invalid=ex.getMessage(); }
    }
}
