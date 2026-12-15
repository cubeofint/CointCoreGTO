package Crazer.cubeofinterest.cointcoregto;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntBinaryOperator;

/** One persisted manifest and ledger for the entire reactor. Stage identity never depends on row order. */
public enum HubReactorPhase {
    FOUNDATION("LuV", "Фундамент", "reactor_nucleus", "Термоядерная капсула", 2),
    COOLING("ZPM", "Охлаждение", "radiator", "Лучистый радиатор", 128),
    MAGNETS("UV", "Магнитные катушки", "boreas_halo", "Полярная катушка", 64),
    POWER("UHV", "Силовые линии", "station_emitter", "Ретранслятор", 48),
    STABILIZERS("UEV", "Стабилизаторы", "clamp", "Захват сухого дока", 32),
    CONTAINMENT("UIV", "Камера удержания", "shipyard_halo", "Контур левитации", 16),
    CONTROL("UXV", "Система управления", "lens", "Линза гелиостата", 12),
    CORE("OpV", "Термоядерное ядро", "dyson_emitter", "Фокусатор короны", 8),
    IGNITION("MAX", "Активация", "confluence", "Сердце двух миров", 2);

    public static final List<HubReactorPhase> ALL = List.of(values());
    public final String tier, title, component, itemName;
    private final int count;

    HubReactorPhase(String tier, String title, String key, String itemName, int count) {
        this.tier = tier;
        this.title = title;
        this.component = "cointcoregto:project/" + key;
        this.itemName = itemName;
        this.count = count;
    }

    public String label() { return tier + " · " + title; }

    static List<HubReactorMaterial> manifest(boolean demo) {
        var rows = new ArrayList<HubReactorMaterial>();
        for (var phase : ALL) {
            switch (phase) {
                case FOUNDATION -> rows.add(material(HubReactorMaterial.DENSE_IRON, demo ? 2 : 5000));
                case COOLING -> rows.add(material(HubReactorMaterial.DENSE_COPPER, demo ? 2 : 2500));
                case MAGNETS -> rows.add(material(HubReactorMaterial.DENSE_STEEL, demo ? 2 : 1000));
                default -> { }
            }
            rows.add(material(phase.component, demo ? 1 : phase.count));
        }
        return List.copyOf(rows);
    }

    private static HubReactorMaterial material(String key, int count) {
        return new HubReactorMaterial(key, "", count, count);
    }

    public static HubReactorPhase of(String id) {
        for (var phase : ALL) if (phase.component.equals(id)) return phase;
        return switch (id) {
            case HubReactorMaterial.DENSE_COPPER -> COOLING;
            case HubReactorMaterial.DENSE_STEEL -> MAGNETS;
            default -> FOUNDATION; // extra building materials, including custom fluids
        };
    }

    static void validate(List<HubReactorMaterial> rows) {
        for (var phase : ALL) {
            int i = HubReactorMaterial.index(rows, phase.component);
            if (i < 0 || !rows.get(i).tag().isEmpty())
                throw new IllegalArgumentException("Нужен компонент " + phase.tier + " · " + phase.component);
        }
    }

    /** The next pair of deliveries opens together. No second stored cursor can drift on restart. */
    static int active(List<HubReactorMaterial> rows, IntBinaryOperator total) {
        int first = ALL.size();
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            if (total.applyAsInt(0,i) < row.normal() || total.applyAsInt(1,i) < row.expert())
                first = Math.min(first, of(row.id()).ordinal());
        }
        return first;
    }

    public int fraction(List<HubReactorMaterial> rows, int side, IntBinaryOperator total) {
        int sum = 0, count = 0;
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            if (of(row.id()) != this) continue;
            sum += (int)(10000L * total.applyAsInt(side, i) / row.goal(side));
            count++;
        }
        return count == 0 ? 0 : sum / count;
    }

    static int progress(List<HubReactorMaterial> rows, int side, IntBinaryOperator total) {
        for (var phase : ALL) {
            int value = phase.fraction(rows, side, total);
            if (value == 10000) continue;
            int start = boundary(phase.ordinal());
            return start + (boundary(phase.ordinal()+1) - start) * value / 10000;
        }
        return 10000;
    }

    public static int boundary(int completed) { return completed * 10000 / ALL.size(); }
}
