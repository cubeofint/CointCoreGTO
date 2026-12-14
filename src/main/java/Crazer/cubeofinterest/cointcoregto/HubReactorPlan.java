package Crazer.cubeofinterest.cointcoregto;

import java.util.Arrays;
import java.util.List;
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

    record Delivery(UUID id, UUID project, UUID player, String node, String item, int amount, Author author) {
        Delivery(UUID id, UUID project, UUID player, String node, String item, int amount) {
            this(id, project, player, node, item, amount, Author.UNKNOWN);
        }
        Delivery {
            Material.find(item);
            if (amount < 1 || amount > 64 || node.isBlank()) throw new IllegalArgumentException("Invalid delivery");
        }
        Material material() { return Material.find(item); }
    }

    record Result(int accepted, HubReactorPlan progress, boolean expedition) {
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
    private final int[][] amounts = new int[2][Material.values().length];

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
        this.nodes = new String[]{normal, expert};
    }

    boolean launching() {
        return project == HubReactorChain.REACTOR && launch != null && launch.position() < HubReactorLaunch.DURATION;
    }

    boolean reactorBuilt() {
        return site.gui() && (previous != null || complete());
    }

    boolean gateBuilt() {
        return site.gui() && (project.ordinal() > HubReactorChain.GATE.ordinal()
                || project == HubReactorChain.GATE && complete());
    }

    boolean canAdvance(HubReactorChain next) {
        return site.gui() && !site.paused() && complete() && !launching() && next != null && next == project.next();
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

    int total(int side, Material mat) { return amounts[side][mat.ordinal()]; }
    int goal(Material mat) { return goal(0,mat); }
    int goal(int side, Material mat) { return rules.goal(project,mat,side); }
    int remaining(int side, Material mat) { return goal(side,mat) - total(side, mat); }

    void credit(String node, Material mat, int count) {
        int side = side(node);
        if (count < 0 || count > remaining(side, mat)) throw new IllegalArgumentException("Invalid project totals");
        amounts[side][mat.ordinal()] += count;
    }

    int accept(Delivery delivery) {
        if (!site.id().equals(delivery.project())) throw new IllegalArgumentException("Different project");
        int take = site.paused() ? 0 : Math.min(delivery.amount(), remaining(side(delivery.node()), delivery.material()));
        credit(delivery.node(), delivery.material(), take);
        return take;
    }

    // Equal weight per material. Never round a partly paid half to completion.
    int progress(int side) {
        int sum = 0;
        for (Material mat : Material.values()) sum += 2000 * total(side, mat) / goal(side,mat);
        return sum;
    }

    int overall() { return (progress(0) + progress(1)) / 2; }
    boolean complete() { return overall() == 10000; }
    boolean sameBuild(HubReactorPlan other) {
        return other != null && site.equals(other.site) && rules.equals(other.rules) && Arrays.deepEquals(amounts, other.amounts);
    }
}
