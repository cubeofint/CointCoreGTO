package Crazer.cubeofinterest.cointcoregto;

import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

import static Crazer.cubeofinterest.cointcoregto.HubReactorPlan.Material;
import static Crazer.cubeofinterest.cointcoregto.HubReactorExpedition.Route;
import static Crazer.cubeofinterest.cointcoregto.HubReactorGrid.Bonus;

/** Stable v1 ordering: stage/material pairs, route cargo pairs, strengths and seconds. */
public record HubReactorRules(List<Integer> values, List<List<HubReactorMaterial>> bills, boolean phased) {
    public HubReactorRules(List<Integer> values, List<List<HubReactorMaterial>> bills) {
        this(values, bills, false);
    }

    public HubReactorRules aurora(boolean demo) {
        var next = new ArrayList<>(bills);
        next.set(HubReactorChain.REACTOR.ordinal(), HubReactorPhase.manifest(demo));
        return new HubReactorRules(values, next, true);
    }
    public static final int CAP = 50_000_000;

    /** Preserve old ledgers and completed phases. Only opt in older active runs explicitly. */
    public HubReactorRules withResonance(boolean demo, int first) {
        if (!phased) return this;
        var all = new ArrayList<>(bills);
        var rows = new ArrayList<>(bill(HubReactorChain.REACTOR));
        for (var phase : HubReactorPhase.ALL) {
            int i = phase.ordinal();
            if (i < first || rows.stream().anyMatch(m -> m.phase()==phase && m.resonance())) continue;
            int amount = demo ? 3 : HubResonanceRules.GOALS.get(i);
            rows.add(new HubReactorMaterial(HubReactorMaterial.RESONANCE,"",amount,amount,1,i,0));
        }
        all.set(HubReactorChain.REACTOR.ordinal(),rows);
        return new HubReactorRules(values,all,true);
    }
    static final int MAX_BYTES = 31_000;
    public static final int CARGO = 60, POWER = 78, TIMES = 84;
    public record Field(String label, int min, int max, int demo, int full) {
        public int initial(boolean small) { return small ? demo : full; }
    }
    public static final List<Field> FIELDS = fields();
    private static final HubReactorRules DEMO = initial(true), FULL = initial(false);

    private static List<Field> fields() {
        var list = new ArrayList<Field>();
        for (var stage : HubReactorChain.ALL) for (var mat : Material.values())
            pair(list,mat,stage.goal(mat,true),stage.goal(mat,false));
        for (var route : HubReactorExpedition.ROUTES) for (var supply : route.cargo)
            pair(list,supply.item(),supply.demo(),supply.full());
        list.add(new Field("Скорость GT",0,100,10,10));
        list.add(new Field("Экономия EU",0,90,15,15));
        list.add(new Field("Добыча блоков",0,200,25,25));
        list.add(new Field("Гелиос · опыт с мобов",0,200,20,20));
        list.add(new Field("Борей · движение",0,100,10,10));
        list.add(new Field("Эдем · лечение",0,200,20,20));
        var gd=HubReactorGrid.DEMO;
        var gf=HubReactorGrid.FULL;
        var ed=HubReactorExpedition.timing(true);
        var ef=HubReactorExpedition.timing(false);
        list.add(seconds("Голосование",gd.poll(),gf.poll()));
        list.add(seconds("Бонус реактора",gd.boost(),gf.boost()));
        list.add(seconds("Перезарядка",gd.recharge(),gf.recharge()));
        list.add(seconds("Выбор маршрута",ed.poll(),ef.poll()));
        list.add(seconds("Полёт в одну сторону",ed.leg(),ef.leg()));
        list.add(seconds("Бонус экспедиции",ed.reward(),ef.reward()));
        if (list.size()!=90) throw new IllegalStateException("Project schema needs migration");
        return List.copyOf(list);
    }
    private static void pair(List<Field> list, Material mat, int demo, int full) {
        var field = new Field(mat.label,1,CAP,demo,full);
        list.add(field);
        list.add(field);
    }
    private static Field seconds(String title, int demo, int full) {
        return new Field(title,10,604800,demo/1000,full/1000);
    }
    private static HubReactorRules initial(boolean demo) {
        return new HubReactorRules(FIELDS.stream().map(f->f.initial(demo)).toList());
    }
    public static HubReactorRules defaults(boolean demo) { return demo ? DEMO : FULL; }

    // Keep the wire defaults and existing games stable. Only a new full run gets production goals.
    static String nucleus(HubReactorChain stage) {
        return "cointcoregto:project/" + stage.key + "_nucleus";
    }

    public HubReactorRules forNewSeason(boolean factorySettings) {
        var next = new ArrayList<>(bills);
        for (var stage : HubReactorChain.ALL) {
            if (!factorySettings && stage != HubReactorChain.REACTOR) continue;
            var rows = new ArrayList<>(bill(stage));
            if (factorySettings && stage == HubReactorChain.REACTOR) {
                rows.replaceAll(row -> {
                    if (!row.tag().isEmpty()) return row;
                    String dense = switch (row.id()) {
                        case "minecraft:iron_ingot" -> HubReactorMaterial.DENSE_IRON;
                        case "minecraft:copper_ingot" -> HubReactorMaterial.DENSE_COPPER;
                        case HubReactorMaterial.STEEL -> HubReactorMaterial.DENSE_STEEL;
                        default -> null;
                    };
                    return dense == null ? row : new HubReactorMaterial(dense, "", row.normal(), row.expert());
                });
            }
            if (HubReactorMaterial.index(rows, nucleus(stage)) < 0) {
                if (rows.size() == HubReactorMaterial.LIMIT)
                    throw new IllegalArgumentException("Освободите строку для термоядерной капсулы LuV в настройках реактора");
                rows.add(new HubReactorMaterial(nucleus(stage), "", 2, 2));
            }
            next.set(stage.ordinal(), rows);
        }
        return new HubReactorRules(values, next, phased);
    }

    boolean includesReactorCapsule() {
        return HubReactorMaterial.index(bill(HubReactorChain.REACTOR), nucleus(HubReactorChain.REACTOR)) >= 0;
    }
    public HubReactorRules(List<Integer> values) { this(values,null); }
    private static List<List<HubReactorMaterial>> legacy(List<Integer> values) {
        var result=new ArrayList<List<HubReactorMaterial>>();
        int at=0;
        for (var stage:HubReactorChain.ALL) {
            var rows=new ArrayList<HubReactorMaterial>();
            for (var mat:Material.values())
                rows.add(new HubReactorMaterial(mat.ids.get(0),"",values.get(at++),values.get(at++)));
            result.add(List.copyOf(rows));
        }
        for (var route:HubReactorExpedition.ROUTES) {
            var rows=new ArrayList<HubReactorMaterial>();
            for (var supply:route.cargo)
                rows.add(new HubReactorMaterial(supply.item().ids.get(0),"",values.get(at++),values.get(at++)));
            result.add(List.copyOf(rows));
        }
        return List.copyOf(result);
    }
    public HubReactorRules {
        values=List.copyOf(values);
        if (values.size()!=FIELDS.size()) throw new IllegalArgumentException("Неверная версия настроек");
        for (int i=0;i<values.size();i++) {
            var f=FIELDS.get(i);
            if (values.get(i)<f.min || values.get(i)>f.max)
                throw new IllegalArgumentException(f.label+" · от "+f.min+" до "+f.max);
        }
        for (int start : new int[]{POWER,POWER+3})
            if (values.get(start)+values.get(start+1)+values.get(start+2)==0)
                throw new IllegalArgumentException(start==POWER ? "Оставьте хотя бы один бонус реактора" : "Оставьте хотя бы один маршрут");
        if (bills==null) bills=legacy(values);
        else {
            if (bills.size()!=9) throw new IllegalArgumentException("Неверное число разделов");
            var checked = new ArrayList<List<HubReactorMaterial>>();
            for (int i=0;i<bills.size();i++) {
                var rows=bills.get(i);
                if (phased && i==HubReactorChain.REACTOR.ordinal()) {
                    if (rows.size()>HubReactorMaterial.TOTAL_LIMIT)
                        throw new IllegalArgumentException("Слишком много строк в смете реактора");
                    checked.add(List.copyOf(rows));
                } else checked.add(HubReactorMaterial.check(rows));
            }
            bills=List.copyOf(checked);
            // Derive the old numeric view from the manifest, so two drafts of the same rules are equal.
            var flat=new ArrayList<Integer>();
            for (int section=0;section<9;section++) {
                var rows=bills.get(section);
                for (int i=0;i<(section<6?5:3);i++) {
                    flat.add(i<rows.size()?rows.get(i).normal():1);
                    flat.add(i<rows.size()?rows.get(i).expert():1);
                }
            }
            flat.addAll(values.subList(POWER,values.size()));
            values=List.copyOf(flat);
        }
        if (phased) {
            HubReactorPhase.validate(bills.get(HubReactorChain.REACTOR.ordinal()));
            // Validate the actual UTF-8 payload before the editor tries to send it.
            encode(values,bills,true);
        }
        for (int i = 0; i < bills.size(); i++) for (var row : bills.get(i))
            if (row.resonance() && (!phased || i!=HubReactorChain.REACTOR.ordinal() || row.phaseIndex()<0
                    || !row.tag().isEmpty() || row.minTier()!=0 || row.weight()!=1 || row.normal()!=row.expert()))
                throw new IllegalArgumentException("У кристаллов Умбры одна общая цель для обоих серверов");
    }
    public List<HubReactorMaterial> bill(HubReactorChain stage) { return bills.get(stage.ordinal()); }
    public int points(HubReactorChain stage, int index) {
        var rows = bill(stage);
        if (!phased || stage != HubReactorChain.REACTOR) return HubReactorMaterial.weight(index,rows.size());
        // The event has its own rankings. Keep the existing 50,000 factory points per node.
        if (rows.get(index).resonance()) return 0;
        var phase = rows.get(index).phase();
        int budget = HubReactorMaterial.weight(phase.ordinal(), HubReactorPhase.ALL.size());
        int rank = 0, count = 0;
        for (int i=0; i<rows.size(); i++) {
            if (rows.get(i).phase() != phase || rows.get(i).resonance()) continue;
            if (i<index) rank++;
            count++;
        }
        return (rank+1)*budget/count - rank*budget/count;
    }
    public List<HubReactorMaterial> bill(Route route) { return bills.get(6+route.ordinal()); }
    public int goal(HubReactorChain stage, Material mat, int side) {
        var rows=bill(stage);
        return rows.get(HubReactorMaterial.index(rows,mat.ids.get(0))).goal(side);
    }
    public int cargo(Route route, int item, int side) { return bill(route).get(item).goal(side); }
    public int percent(Bonus b) { return values.get(POWER+b.ordinal()); }
    public int percent(Route r) { return values.get(POWER+3+r.ordinal()); }
    public String amount(Bonus b) {
        return percent(b)==0 ? "Выкл." : (b==Bonus.ECONOMY?"−":"+")+percent(b)+"%";
    }
    public String effect(Route r) {
        return percent(r)==0 ? "Маршрут отключён" : "+"+percent(r)+"%"+switch (r) {
            case HELIOS -> " опыта с мобов";
            case BOREAS -> " скорости движения";
            case EDEN -> " к лечению";
        };
    }
    private int ms(int index) { return values.get(TIMES+index)*1000; }
    public HubReactorGrid.Timing grid() { return new HubReactorGrid.Timing(ms(0)+ms(1)+ms(2),ms(0),ms(1)); }
    public HubReactorExpedition.Timing flight() { return new HubReactorExpedition.Timing(ms(3),ms(4),ms(5)); }

    HubReactorRules withCargo(HubReactorRules latest) {
        if (equals(latest)) return this;
        var copy=new ArrayList<>(values);
        for (int i=CARGO;i<POWER;i++) copy.set(i,latest.values.get(i));
        var next=new ArrayList<>(bills);
        for (int i=6;i<9;i++) next.set(i,latest.bills.get(i));
        return new HubReactorRules(copy,next,phased);
    }

    String serialize() {
        return encode(values,bills,phased);
    }

    private static String encode(List<Integer> values,List<List<HubReactorMaterial>> bills,boolean phased) {
        boolean v1=!phased && bills.equals(legacy(values));
        var reactor=bills.get(HubReactorChain.REACTOR.ordinal());
        boolean scoped=phased && (reactor.size()>HubReactorMaterial.LIMIT || reactor.stream().anyMatch(r -> r.phaseIndex()>=0));
        var out=new StringJoiner(",",v1?"v1:":scoped?"v5:":phased?"v4:":"v3:","");
        for (int i=v1?0:POWER;i<values.size();i++) out.add(values.get(i).toString());
        if (v1) return out.toString();
        var text=new StringBuilder(out.toString());
        for (var rows:bills) {
            var section=new StringJoiner(";");
            for (var r:rows) section.add(r.id()+","+r.tag()+","+r.normal()+","+r.expert()+","+r.weight()
                    +(scoped?","+r.phaseIndex()+","+r.minTier():""));
            text.append('|').append(section);
        }
        if (text.length()>MAX_BYTES) throw new IllegalArgumentException("Слишком большой список материалов");
        return text.toString();
    }
    static HubReactorRules parse(String data) {
        boolean v1=data.startsWith("v1:");
        boolean scoped=data.startsWith("v5:");
        boolean phased=scoped || data.startsWith("v4:");
        boolean weighted=phased || data.startsWith("v3:");
        if ((!v1 && !weighted && !data.startsWith("v2:")) || data.length()>MAX_BYTES) throw new IllegalArgumentException("Project rules version");
        String[] parts=data.substring(3).split("\\|",11);
        if (parts.length!=(v1?1:10)) throw new IllegalArgumentException("Project sections");
        var list=new ArrayList<Integer>();
        if (!v1) list.addAll(java.util.Collections.nCopies(POWER,1));
        for (var s:parts[0].split(",",91)) list.add(Integer.parseInt(s));
        if (v1) return new HubReactorRules(list);
        var bills=new ArrayList<List<HubReactorMaterial>>();
        for (int i=1;i<parts.length;i++) {
            var rows=new ArrayList<HubReactorMaterial>();
            int limit=scoped && i==1+HubReactorChain.REACTOR.ordinal() ? HubReactorMaterial.TOTAL_LIMIT : HubReactorMaterial.LIMIT;
            var encoded=parts[i].split(";",limit+1);
            if (encoded.length>limit) throw new IllegalArgumentException("Project material limit");
            for (var line:encoded) {
                var f=line.split(",",8);
                if (f.length!=(scoped?7:weighted?5:4)) throw new IllegalArgumentException("Project material");
                int weight=weighted?Integer.parseInt(f[4]):HubReactorMaterial.defaultWeight(f[0]);
                rows.add(new HubReactorMaterial(f[0],f[1],Integer.parseInt(f[2]),Integer.parseInt(f[3]),weight,
                        scoped?Integer.parseInt(f[5]):-1,scoped?Integer.parseInt(f[6]):-1));
            }
            bills.add(rows);
        }
        return new HubReactorRules(list,bills,phased);
    }

    String validate(HubReactorPlan active) {
        if (phased != active.rules.phased && !(phased && active.site.gui() && active.site.demo() && active.site.paused()
                && active.previous == null && !active.hasDeliveries() && active.launch == null))
            return "Сменить схему можно до старта или в пустом демо на паузе";
        if (active.phased()) {
            int current = active.phase();
            var next = bill(active.project);
            for (var phase : HubReactorPhase.ALL) {
                if (phase.ordinal() >= current) break;
                var previous = active.rows.stream().filter(r -> r.phase() == phase).toList();
                if (!previous.equals(next.stream().filter(r -> r.phase() == phase).toList()))
                    return phase.label() + " · этап уже завершён";
            }
        }
        for (var p=active;p!=null;p=p.previous) {
            var rows=bill(p.project);
            if (p.complete()) {
                if (!rows.equals(p.rows)) return p.project.title+" · этап уже завершён";
            } else {
                String error=validateBill(p.project.title,p.rows,rows,p::total);
                if (!error.isEmpty()) return error;
            }
        }
        return "";
    }

    static String validateBill(String title, List<HubReactorMaterial> before, List<HubReactorMaterial> after,
                               java.util.function.IntBinaryOperator total) {
        long left=0;
        for (var r:after) left+=(long)r.normal()+r.expert();
        for (int i=0;i<before.size();i++) {
            var old=before.get(i);
            int next=HubReactorMaterial.index(after,old.ledgerKey());
            for (int side=0;side<2;side++) {
                int n=total.applyAsInt(side,i);
                if (n==0) continue;
                if (next<0 || !old.sameItem(after.get(next)))
                    return title+" · уже сданный ресурс нельзя заменить или удалить · "+old.label();
                if (n>after.get(next).goal(side))
                    return title+(side==0?" · Normal":" · Expert")+" · уже сдано "+n+" · "+old.label();
                left-=n;
            }
        }
        return left>0?"":"Оставьте хотя бы один предмет для последней сдачи";
    }
}
