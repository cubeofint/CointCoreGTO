package Crazer.cubeofinterest.cointcoregto;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Each game node supplies its own half, without transferring items. */
public final class HubReactorPlan {
    public enum Material {
        IRON("Железо", 8, 5000, "minecraft:iron_ingot"),
        COPPER("Медь", 4, 2500, "minecraft:copper_ingot"),
        STEEL("Стальные пластины", 2, 1000, "gtceu:steel_plate", "ad_astra:steel_plate"),
        CIRCUIT("Электронные схемы", 1, 250, "gtceu:basic_electronic_circuit"),
        MOTOR("Двигатели LV", 1, 50, "gtceu:lv_electric_motor");

        public final String label;
        public final List<String> ids;
        private final int demo, full;

        Material(String label, int demo, int full, String... ids) {
            this.label = label;
            this.demo = demo;
            this.full = full;
            this.ids = List.of(ids);
        }

        public int goal(boolean small) { return small ? demo : full; }

        // Every material on either node represents exactly 1/10 of the whole project.
        public int points(boolean small, int accepted) { return accepted * 10_000 / goal(small); }

        static Material find(String item) {
            for (Material m : values()) if (m.ids.contains(item)) return m;
            throw new IllegalArgumentException("Unknown project item");
        }
    }

    record Site(UUID id, int x, int y, int z, boolean demo, boolean paused, boolean gui) {
        Site(UUID id, int x, int y, int z, boolean demo, boolean paused) {
            this(id, x, y, z, demo, paused, false);
        }

        static Site gui(UUID id, boolean demo, boolean paused) {
            return new Site(id, 0, 0, 0, demo, paused, true);
        }
    }

    record Author(String name, UUID team, String teamName) {
        private static final java.util.regex.Pattern UNSAFE = java.util.regex.Pattern.compile("§.|[\\p{Cc}\\p{Cf}]");
        static final Author UNKNOWN = new Author("", null, "");
        Author {
            name = clean(name, 32);
            teamName = team == null ? "" : clean(teamName, 64);
        }

        private static String clean(String value, int max) {
            if (value == null) return "";
            String s = UNSAFE.matcher(value).replaceAll("").strip();
            return s.length() <= max ? s : s.substring(0, Character.isHighSurrogate(s.charAt(max-1)) ? max-1 : max);
        }
    }

    record Delivery(UUID id, UUID project, UUID player, String node, String item, int amount, Author author,
                    String requirement, String tag, boolean network, int flightTier) {
        Delivery(UUID id, UUID project, UUID player, String node, String item, int amount, Author author,
                String requirement, String tag, boolean network) {
            this(id,project,player,node,item,amount,author,requirement,tag,network,network?0:-1);
        }
        Delivery(UUID id, UUID project, UUID player, String node, String item, int amount, Author author,
                String requirement, String tag) {
            this(id,project,player,node,item,amount,author,requirement,tag,false);
        }
        Delivery(UUID id, UUID project, UUID player, String node, String item, int amount, Author author) {
            this(id,project,player,node,item,amount,author,Material.find(item).ids.get(0),"");
        }
        Delivery(UUID id, UUID project, UUID player, String node, String item, int amount) {
            this(id, project, player, node, item, amount, Author.UNKNOWN);
        }
        Delivery {
            String resource=HubReactorMaterial.ledgerResource(requirement);
            if (network ? flightTier<0 || flightTier>=HubReactorPhase.ALL.size() : flightTier!=-1)
                throw new IllegalArgumentException("Invalid freight tier");
            if (!HubReactorMaterial.resource(item) || !HubReactorMaterial.resource(resource)
                    || !tag.isEmpty() && !HubReactorMaterial.valid(tag)
                    || (HubReactorMaterial.liquid(item) || HubReactorMaterial.liquid(resource))
                        && (!network || !item.equals(resource) || !tag.isEmpty()))
                throw new IllegalArgumentException("Invalid receipt item");
            if (amount < 1 || amount > (network ? HubReactorRules.CAP : 64) || node.isBlank())
                throw new IllegalArgumentException("Invalid delivery");
        }
        // The game thread checked the actual stack against the tag. Recheck that exact rule under the SQL lock.
        int index(List<HubReactorMaterial> rows) {
            int i=HubReactorMaterial.index(rows,requirement);
            return i>=0 && rows.get(i).ledgerKey().equals(requirement) && rows.get(i).tag().equals(tag) ? i : -1;
        }
        // Before requirement IDs, a receipt could store the physical item (e.g. the other steel plate).
        // A phase-qualified request must never match that same item in another phase.
        boolean matchesReceipt(String stored) {
            return requirement.equals(stored)
                    || requirement.equals(HubReactorMaterial.ledgerResource(requirement)) && item.equals(stored);
        }
    }

    record Result(int accepted, HubReactorPlan progress, boolean expedition, HubReactorQuota quota) {
        Result(int accepted, HubReactorPlan progress, boolean expedition) { this(accepted,progress,expedition,null); }
        Result(int accepted, HubReactorPlan progress) { this(accepted,progress,false); }
    }

    final HubReactorRules rules;
    final Site site;
    final HubReactorChain project;
    final HubReactorPlan previous;
    final UUID run;
    // Absent for pre-launch builds. Never infer a new live event from historical totals.
    HubReactorLaunch launch;
    private final String[] nodes;
    final List<HubReactorMaterial> rows;
    private final Map<String,Integer> ledgerIndices = new HashMap<>();
    private final int[][] amounts;

    HubReactorPlan(Site site, String normal, String expert) {
        this(site, normal, expert, HubReactorRules.defaults(site.demo()), null);
    }

    HubReactorPlan(Site site, String normal, String expert, HubReactorRules rules, HubReactorPlan previous) {
        this.rules = rules;
        if (normal.isBlank() || expert.isBlank() || normal.equals(expert)) throw new IllegalArgumentException("Invalid game nodes");
        this.site = site;
        this.previous = previous;
        this.run = previous == null ? site.id() : previous.run;
        this.project = previous == null ? HubReactorChain.REACTOR : previous.project.next();
        this.rows = rules.bill(project);
        for (int i=0;i<rows.size();i++) {
            if (ledgerIndices.put(rows.get(i).ledgerKey(),i)!=null)
                throw new IllegalArgumentException("Duplicate project receipt key");
        }
        this.amounts = new int[2][rows.size()];
        this.nodes = new String[]{normal, expert};
    }

    boolean launching() {
        return project == HubReactorChain.REACTOR && launch != null && launch.position() < HubReactorLaunch.DURATION;
    }

    boolean waitingForSite() {
        return project == HubReactorChain.REACTOR && launch != null && launch.waiting();
    }

    boolean showScheduled() {
        return launching() && !waitingForSite();
    }

    boolean reactorBuilt() {
        return site.gui() && (previous != null || complete());
    }

    boolean gateBuilt() {
        return site.gui() && (project.ordinal() > HubReactorChain.GATE.ordinal()
                || project == HubReactorChain.GATE && complete());
    }

    boolean canAdvance(HubReactorChain next) {
        return !phased() && site.gui() && !site.paused() && complete() && !launching() && next != null && next == project.next();
    }

    boolean canResetDemo() {
        if (!site.gui() || !site.demo() || !site.paused() || showScheduled()) return false;
        return previous != null || hasDeliveries();
    }

    boolean hasDeliveries() {
        // A small delivery can still display as 0% for custom quotas.
        for (int[] side : amounts) for (int count : side) if (count > 0) return true;
        return false;
    }

    // Rehydrate the ordered stages first. Totals for each come from the receipt ledger.
    HubReactorPlan successor(UUID id, String key) {
        var next = project.next();
        if (!site.gui() || next == null || !next.key.equals(key) || find(id) != null)
            throw new IllegalStateException("Inconsistent project chain");
        return new HubReactorPlan(Site.gui(id, site.demo(), site.paused()), nodes[0], nodes[1], rules, this);
    }

    HubReactorPlan find(UUID id) {
        for (var plan = this; plan != null; plan = plan.previous)
            if (plan.site.id().equals(id)) return plan;
        return null;
    }

    int side(String node) {
        if (nodes[0].equals(node)) return 0;
        if (nodes[1].equals(node)) return 1;
        throw new IllegalArgumentException("Not a participating game node");
    }

    int total(int side, int i) { return amounts[side][i]; }
    int index(String id) {
        Integer i=ledgerIndices.get(id);
        if (i==null && HubReactorMaterial.OTHER_STEEL.equals(id)) i=ledgerIndices.get(HubReactorMaterial.STEEL);
        return i==null ? -1 : i;
    }
    int total(int side, Material mat) { return total(side,index(mat.ids.get(0))); }
    int goal(Material mat) { return goal(0,mat); }
    int goal(int side, Material mat) { return rules.goal(project,mat,side); }
    boolean phased() { return project == HubReactorChain.REACTOR && rules.phased(); }
    int phase() { return phased() ? HubReactorPhase.active(rows, this::total) : -1; }
    boolean open(int i) { return !rows.get(i).resonance() && (!phased() || rows.get(i).phase().ordinal() == phase()); }
    int resonanceIndex() {
        if (!phased()) return -1;
        int current = phase();
        for (int i=0; i<rows.size(); i++)
            if (rows.get(i).resonance() && rows.get(i).phaseIndex()==current) return i;
        return -1;
    }

    void creditResonance(int i, int accepted) {
        if (i<0 || !rows.get(i).resonance() || accepted<=0 || accepted>remaining(0,i))
            throw new IllegalArgumentException("Invalid Umbra receipt");
        amounts[0][i] += accepted;
        amounts[1][i] += accepted;
    }
    int acceptable(int side, int i) { return open(i) ? remaining(side,i) : 0; }
    int remaining(int side, int i) { return rows.get(i).goal(side)-total(side,i); }
    int remaining(int side, Material mat) { return remaining(side,index(mat.ids.get(0))); }

    void credit(String node, Material mat, int count) { credit(node,index(mat.ids.get(0)),count); }
    void credit(String node, int i, int count) {
        int side=side(node);
        if (i<0 || count<0 || count>remaining(side,i)) throw new IllegalArgumentException("Invalid project totals");
        amounts[side][i]+=count;
    }

    int accept(Delivery delivery) {
        return accept(delivery,delivery.amount());
    }

    int accept(Delivery delivery,int allowance) {
        if (!site.id().equals(delivery.project())) throw new IllegalArgumentException("Different project");
        int i=delivery.index(rows);
        if (site.paused() || i<0 || !open(i) || delivery.flightTier()<rows.get(i).minTier()) return 0;
        int take=Math.min(allowance,Math.min(delivery.amount(),remaining(side(delivery.node()),i)));
        credit(delivery.node(),i,take);
        return take;
    }

    // Equal weight per material. Never round a partly paid half to completion.
    int progress(int side) {
        if (phased()) return HubReactorPhase.progress(rows, side, this::total);
        int sum=0;
        for (int i=0;i<rows.size();i++) sum+=(int)(10000L*total(side,i)/rows.get(i).goal(side));
        return sum/rows.size();
    }

    int overall() { return (progress(0) + progress(1)) / 2; }

    // Public material progress only. A completed bill may still be waiting for the hub build.
    String menuMarker() {
        HubReactorPlan reactor = this;
        while (reactor.previous != null) reactor = reactor.previous;
        int paid = reactor.overall();
        String state = site.paused() ? "paused" : paid < 10000 ? "collecting"
                : reactor.launching() ? "waiting" : "live";
        return "coint:reactor:1:" + paid + ":" + state + ":" + (site.demo() ? "demo" : "full");
    }

    boolean complete() { return overall() == 10000; }
    boolean sameBuild(HubReactorPlan other) {
        return other != null && site.equals(other.site) && rules.equals(other.rules) && Arrays.deepEquals(amounts, other.amounts);
    }
}
