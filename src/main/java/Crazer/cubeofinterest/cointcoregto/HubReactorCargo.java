package Crazer.cubeofinterest.cointcoregto;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static Crazer.cubeofinterest.cointcoregto.HubReactorPhase.*;

/**
 * Factory bills for a new Aurora season. Keep the hub independent of GT, AE2,
 * ProjectParts and ZenithTier. The ordinal of a phase is its corresponding tier.
 */
public final class HubReactorCargo {
    private HubReactorCargo() {}

    // Processing and shipping tiers belong to the cargo, not the current construction phase.
    // Reusing the same supply in a later phase keeps earlier teams involved.
    private enum Supply {
        IRON("dense_iron", "Железная плита высокой плотности", FOUNDATION, 8),
        COPPER("dense_copper", "Медная плита высокой плотности", FOUNDATION, 8),
        STEEL("dense_steel", "Стальная плита высокой плотности", FOUNDATION, 8),
        TRUSS("truss", "Силовая ферма", FOUNDATION, 12),
        BUS("microbus", "Сигнальная шина", FOUNDATION, 4),
        SEAL("seal", "Герметичная муфта", FOUNDATION, 8),
        WINDING("winding", "Обмотка индуктора", FOUNDATION, 32),
        COOLANT("coolant", "Кассета теплообменника", FOUNDATION, 64),
        DAMPER("damper", "Стержень регулирования", FOUNDATION, 32),
        SHIELD("reactor_shield", "Броня магнитопровода", FOUNDATION, 64),
        THERMOS("thermos", "Криогенная колба", COOLING, 128),
        ARC("arc", "Сектор магнитной дуги", COOLING, 128),
        PRISM("prism", "Векторная призма", COOLING, 32),
        RADAR("boreas_scanner", "Радар ледника", MAGNETS, 2_048),
        DOCK("station_rail", "Стыковочный узел", MAGNETS, 4_096),
        SCOPE("station_scanner", "Телескоп наблюдения", POWER, 4_096),
        KEEL("keel", "Килевая балка", STABILIZERS, 2_048),
        ARMOR("shipyard_shield", "Броня стапеля", STABILIZERS, 8_192),
        WELDER("welder", "Сварочный манипулятор", STABILIZERS, 16_384),
        CARRIAGE("shipyard_rail", "Транспортная каретка", STABILIZERS, 16_384),
        TURBINE("shipyard_chamber", "Ионная турбина", CONTAINMENT, 32_768),
        FOIL("foil", "Зеркальная мембрана", CONTROL, 8_192),
        SAIL("sail", "Фотонный парус", CONTROL, 32_768),
        PETAL("dyson_shield", "Лепесток отражателя", CONTROL, 65_536),
        SIGHT("dyson_scanner", "Звёздный визир", CORE, 131_072),
        LATTICE("lattice", "Решётка сопряжения", IGNITION, 262_144),
        RESONATOR("resonator", "Парный резонатор", IGNITION, 524_288),

        // Goals in mB, weight per 1,000 mB.
        HELIUM("gtceu:helium", "Гелий", FOUNDATION, 4),
        SOLDER("gtceu:soldering_alloy", "Припой", FOUNDATION, 8),
        WATER("gtceu:distilled_water", "Дистиллированная вода", FOUNDATION, 2),
        NITROGEN("gtceu:nitrogen", "Азот", FOUNDATION, 16),
        ARGON("gtceu:argon", "Аргон", COOLING, 256),
        DEUTERIUM("gtceu:deuterium", "Дейтерий", MAGNETS, 256),
        LUBRICANT("gtceu:lubricant", "Смазка", POWER, 1_024),
        TRITIUM("gtceu:tritium", "Тритий", STABILIZERS, 4_096),
        XENON("gtceu:xenon", "Ксенон", CONTROL, 32_768),
        KRYPTON("gtceu:krypton", "Криптон", CONTROL, 32_768);

        private final String id, name;
        private final int minimum, weight;

        Supply(String key, String name, HubReactorPhase tier, int weight) {
            boolean fluid = key.startsWith("gtceu:");
            this.id = fluid ? HubReactorMaterial.fluid(key) : "cointcoregto:project/" + key;
            this.name = fluid ? name + " · мБ" : name;
            this.minimum = tier.ordinal();
            this.weight = weight;
        }

        HubReactorMaterial forPhase(HubReactorPhase phase, int count) {
            return new HubReactorMaterial(id, "", count, count, weight, phase.ordinal(), minimum);
        }
    }

    private static final Map<String, String> LABELS = Arrays.stream(Supply.values())
            .collect(Collectors.toUnmodifiableMap(s -> s.id, s -> s.name));

    public static String label(String id) { return LABELS.get(id); }

    private static HubReactorMaterial primary(HubReactorPhase phase, int count, int weight) {
        return new HubReactorMaterial(phase.component, "", count, count, weight, phase.ordinal(), phase.ordinal());
    }

    private static final List<HubReactorMaterial> FULL = List.of(
            Supply.IRON.forPhase(FOUNDATION, 20_000),
            Supply.COPPER.forPhase(FOUNDATION, 5_000),
            Supply.STEEL.forPhase(FOUNDATION, 2_500),
            Supply.TRUSS.forPhase(FOUNDATION, 2_048),
            Supply.BUS.forPhase(FOUNDATION, 1_024),
            Supply.SOLDER.forPhase(FOUNDATION, 2_880_000),
            Supply.HELIUM.forPhase(FOUNDATION, 1_000_000),
            primary(FOUNDATION, 40, 256),

            Supply.COPPER.forPhase(COOLING, 25_000),
            Supply.SEAL.forPhase(COOLING, 2_048),
            Supply.COOLANT.forPhase(COOLING, 256),
            Supply.THERMOS.forPhase(COOLING, 4_096),
            Supply.WATER.forPhase(COOLING, 20_000_000),
            Supply.NITROGEN.forPhase(COOLING, 12_000_000),
            primary(COOLING, 256, 512),

            Supply.STEEL.forPhase(MAGNETS, 10_000),
            Supply.WINDING.forPhase(MAGNETS, 4_096),
            Supply.ARC.forPhase(MAGNETS, 4_096),
            Supply.RADAR.forPhase(MAGNETS, 64),
            Supply.HELIUM.forPhase(MAGNETS, 10_000_000),
            Supply.ARGON.forPhase(MAGNETS, 4_000_000),
            primary(MAGNETS, 64, 4_096),

            Supply.COPPER.forPhase(POWER, 20_000),
            Supply.BUS.forPhase(POWER, 12_288),
            Supply.DOCK.forPhase(POWER, 128),
            Supply.SCOPE.forPhase(POWER, 64),
            Supply.SOLDER.forPhase(POWER, 14_400_000),
            Supply.DEUTERIUM.forPhase(POWER, 8_000_000),
            primary(POWER, 64, 8_192),

            Supply.IRON.forPhase(STABILIZERS, 25_000),
            Supply.DAMPER.forPhase(STABILIZERS, 640),
            Supply.KEEL.forPhase(STABILIZERS, 2_048),
            Supply.ARMOR.forPhase(STABILIZERS, 128),
            Supply.WELDER.forPhase(STABILIZERS, 32),
            Supply.LUBRICANT.forPhase(STABILIZERS, 8_000_000),
            primary(STABILIZERS, 64, 16_384),

            Supply.STEEL.forPhase(CONTAINMENT, 15_000),
            Supply.SHIELD.forPhase(CONTAINMENT, 1_024),
            Supply.KEEL.forPhase(CONTAINMENT, 4_096),
            Supply.CARRIAGE.forPhase(CONTAINMENT, 48),
            Supply.TURBINE.forPhase(CONTAINMENT, 20),
            Supply.DEUTERIUM.forPhase(CONTAINMENT, 12_000_000),
            Supply.TRITIUM.forPhase(CONTAINMENT, 4_000_000),
            primary(CONTAINMENT, 16, 32_768),

            Supply.BUS.forPhase(CONTROL, 8_192),
            Supply.WINDING.forPhase(CONTROL, 4_096),
            Supply.PRISM.forPhase(CONTROL, 2_048),
            Supply.FOIL.forPhase(CONTROL, 4_096),
            Supply.SAIL.forPhase(CONTROL, 256),
            Supply.XENON.forPhase(CONTROL, 1_000_000),
            primary(CONTROL, 32, 65_536),

            Supply.COPPER.forPhase(CORE, 25_000),
            Supply.TRUSS.forPhase(CORE, 2_048),
            Supply.SAIL.forPhase(CORE, 256),
            Supply.PETAL.forPhase(CORE, 64),
            Supply.SIGHT.forPhase(CORE, 16),
            Supply.ARGON.forPhase(CORE, 12_000_000),
            Supply.KRYPTON.forPhase(CORE, 4_000_000),
            primary(CORE, 12, 131_072),

            Supply.STEEL.forPhase(IGNITION, 20_000),
            Supply.TRUSS.forPhase(IGNITION, 4_096),
            Supply.LATTICE.forPhase(IGNITION, 2_048),
            Supply.RESONATOR.forPhase(IGNITION, 4),
            Supply.TRITIUM.forPhase(IGNITION, 12_000_000),
            Supply.XENON.forPhase(IGNITION, 6_000_000),
            primary(IGNITION, 2, 1_048_576)
    );

    static List<HubReactorMaterial> manifest(boolean demo) {
        if (!demo) return FULL;
        // The small test bill keeps the same nine gates and load limits without industrial volumes.
        var rows = new ArrayList<HubReactorMaterial>();
        for (var m : FULL) {
            var phase = m.phase();
            boolean required = phase.component.equals(m.id());
            boolean plate = switch (phase) {
                case FOUNDATION -> m.id().equals(Supply.IRON.id);
                case COOLING -> m.id().equals(Supply.COPPER.id);
                case MAGNETS -> m.id().equals(Supply.STEEL.id);
                default -> false;
            };
            if (required || plate) {
                int count = required ? 1 : 2;
                rows.add(new HubReactorMaterial(m.id(), "", count, count, m.weight(), phase.ordinal(), phase.ordinal()));
            }
        }
        return List.copyOf(rows);
    }
}
