package Crazer.cubeofinterest.cointcoregto;

import java.util.ArrayList;
import java.util.List;
import java.util.StringJoiner;

import static Crazer.cubeofinterest.cointcoregto.HubReactorPlan.Material;
import static Crazer.cubeofinterest.cointcoregto.HubReactorExpedition.Route;
import static Crazer.cubeofinterest.cointcoregto.HubReactorGrid.Bonus;

/** Stable v1 ordering: stage/material pairs, route cargo pairs, strengths and seconds. */
public record HubReactorRules(List<Integer> values) {
    public static final int CAP = 1_000_000;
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
    }
    public int goal(HubReactorChain stage, Material mat, int side) {
        return values.get(stage.ordinal()*10+mat.ordinal()*2+side);
    }
    public int cargo(Route route, int item, int side) { return values.get(CARGO+route.ordinal()*6+2*item+side); }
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
        return new HubReactorRules(copy);
    }

    String serialize() {
        var out=new StringJoiner(",","v1:","");
        values.forEach(n->out.add(n.toString()));
        return out.toString();
    }
    static HubReactorRules parse(String data) {
        if (!data.startsWith("v1:") || data.length()>1024) throw new IllegalArgumentException("Project rules version");
        var list=new ArrayList<Integer>();
        for (var s:data.substring(3).split(",",-1)) list.add(Integer.parseInt(s));
        return new HubReactorRules(list);
    }

    String validate(HubReactorPlan active) {
        for (var p=active;p!=null;p=p.previous) {
            boolean done=p.complete(), missing=false;
            for (var mat:Material.values()) for (int side=0;side<2;side++) {
                int next=goal(p.project,mat,side), accepted=p.total(side,mat);
                if (done && next!=p.goal(side,mat)) return p.project.title+" · этап уже завершён";
                if (next<accepted) return minimum(p.project.title,mat,side,accepted);
                missing |= next>accepted;
            }
            if (!done && !missing) return "Оставьте хотя бы один предмет для последней сдачи";
        }
        return "";
    }
    static String minimum(String title, Material mat, int side, int accepted) {
        return title+" · "+mat.label+(side==0?" · Normal":" · Expert")+" · уже сдано "+accepted;
    }
}
