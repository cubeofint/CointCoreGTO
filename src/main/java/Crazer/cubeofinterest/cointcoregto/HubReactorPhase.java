package Crazer.cubeofinterest.cointcoregto;

import java.util.List;
import java.util.function.IntBinaryOperator;

/** One persisted manifest and ledger for the entire reactor. Stage identity never depends on row order. */
public enum HubReactorPhase {
    FOUNDATION("LuV", "Фундамент", "reactor_nucleus", "Термоядерная капсула"),
    COOLING("ZPM", "Охлаждение", "radiator", "Лучистый радиатор"),
    MAGNETS("UV", "Магнитные катушки", "boreas_halo", "Полярная катушка"),
    POWER("UHV", "Силовые линии", "station_emitter", "Ретранслятор"),
    STABILIZERS("UEV", "Стабилизаторы", "clamp", "Захват сухого дока"),
    CONTAINMENT("UIV", "Камера удержания", "shipyard_halo", "Контур левитации"),
    CONTROL("UXV", "Система управления", "lens", "Линза гелиостата"),
    CORE("OpV", "Термоядерное ядро", "dyson_emitter", "Фокусатор короны"),
    IGNITION("MAX", "Активация", "confluence", "Сердце двух миров");

    public static final List<HubReactorPhase> ALL = List.of(values());
    public final String tier, title, component, itemName;

    HubReactorPhase(String tier, String title, String key, String itemName) {
        this.tier = tier;
        this.title = title;
        this.component = "cointcoregto:project/" + key;
        this.itemName = itemName;
    }

    public String label() { return tier + " · " + title; }

    static List<HubReactorMaterial> manifest(boolean demo) {
        return HubReactorCargo.manifest(demo);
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
            var bill = rows.stream().filter(r -> r.phase()==phase).toList();
            if (bill.stream().noneMatch(r -> r.id().equals(phase.component) && r.tag().isEmpty()))
                throw new IllegalArgumentException("Нужен компонент " + phase.tier + " · " + phase.component);
            HubReactorMaterial.checkUnique(bill);
        }
    }

    /** The next pair of deliveries opens together. No second stored cursor can drift on restart. */
    static int active(List<HubReactorMaterial> rows, IntBinaryOperator total) {
        int first = ALL.size();
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            if (total.applyAsInt(0,i) < row.normal() || total.applyAsInt(1,i) < row.expert())
                first = Math.min(first, row.phase().ordinal());
        }
        return first;
    }

    public int fraction(List<HubReactorMaterial> rows, int side, IntBinaryOperator total) {
        int sum = 0, count = 0;
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i);
            if (row.phase() != this) continue;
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
