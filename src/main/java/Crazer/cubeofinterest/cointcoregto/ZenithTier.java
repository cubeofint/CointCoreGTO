package Crazer.cubeofinterest.cointcoregto;

/** In-flight snapshots store ordinals. Sections share one payload in addition to their volume limits. */
public enum ZenithTier {
    LUV("LuV", 600, 1, 1_024, 1_000_000, 0x13dfff),
    ZPM("ZPM", 600, 1, 4_096, 2_000_000, 0x40ff9c),
    UV ("UV",  420, 1, 8_192, 4_000_000, 0xb19cff),
    UHV("UHV", 360, 2, 16_384, 6_000_000, 0xff637e),
    UEV("UEV", 300, 3, 32_768, 8_000_000, 0xffaa3b),
    UIV("UIV", 240, 4, 65_536, 12_000_000, 0x4c8eff),
    UXV("UXV", 180, 6, 131_072, 16_000_000, 0xf854e6),
    OPV("OpV", 120, 8, 262_144, 24_000_000, 0xffde6a),
    MAX("MAX",  60,12, 1_048_576, 50_000_000, 0xe5feff);

    private static final ZenithTier[] TIERS = values();
    private final String label;
    private final int ticks, slots, items, fluid, color;

    ZenithTier(String label, int ticks, int slots, int items, int fluid, int color) {
        this.label = label;
        this.ticks = ticks;
        this.slots = slots;
        this.items = items;
        this.fluid = fluid;
        this.color = color;
    }

    public String label() { return label; }
    public int ticks() { return ticks; }
    public int slots() { return slots; }
    public int items() { return items; }
    public int fluid() { return fluid; }
    public int color() { return color; }
    public boolean automatic() { return ordinal() >= UEV.ordinal(); }
    public boolean supports(int minTier) { return minTier >= -1 && ordinal() >= minTier; }
    public static String upgradeHint(int minTier) {
        return "Нужен «Зенит» " + TIERS[minTier].label() + ". Дострой четыре башни.";
    }
    public int capacity(String id) { return HubReactorMaterial.liquid(id) ? fluid : items; }

    // Thousandths of a unit keep partial buckets exact, including across several lines.
    public long payload() { return items * 1_000L; }
    public static long mass(String resource, int weight, int amount) {
        return (long) weight * amount * (HubReactorMaterial.liquid(resource) ? 1L : 1_000L);
    }
    public int loadLimit(String resource, int weight, long used) {
        if (used < 0 || used >= payload()) return 0;
        return (int) Math.min(capacity(resource), (payload() - used) / mass(resource, weight, 1));
    }
    public static ZenithTier at(int index) {
        return index >= 0 && index < TIERS.length ? TIERS[index] : null;
    }
}
