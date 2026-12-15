package Crazer.cubeofinterest.cointcoregto;

import java.util.List;

import static Crazer.cubeofinterest.cointcoregto.HubReactorPlan.Material;

/**
 * Append-only project catalogue. Stable keys are used in SQL and commands.
 * Bills define factory defaults. Live requirements are stored per hub and mode.
 */
public enum HubReactorChain {
    REACTOR("reactor", "Реактор", "Общая энергосистема Normal и Expert",
            "Два силовых контура питают единое ядро. Каждый сервер собирает свою половину реактора.",
            0xff5fe2fa, null, null),
    GATE("gate", "Орбитальные врата", "Путь с поверхности на орбиту",
            "Секции магнитного кольца удерживают проход к будущей орбитальной станции.",
            0xff69baff, new Bill(4,8,4,2,1), new Bill(2500,5000,2000,500,100)),
    STATION("station", "Орбитальная станция", "База для строительства верфи",
            "Жилые модули, солнечные панели и стыковочные узлы образуют первый город на орбите.",
            0xff69e2c6, new Bill(10,4,8,2,2), new Bill(5000,2500,5000,500,250)),
    SHIPYARD("shipyard", "Межзвёздная верфь", "Сборка экспедиционного флота",
            "В открытых доках собирают корабли, которые доставят солнечные коллекторы к звезде.",
            0xffb49aff, new Bill(8,4,10,2,4), new Bill(5000,2000,5000,1000,500)),
    DYSON("dyson", "Сфера Дайсона", "Сбор энергии звезды",
            "Рой коллекторов окружает звезду. Накопленная энергия понадобится для открытия портала.",
            0xffffbf63, new Bill(8,10,8,5,4), new Bill(5000,5000,5000,2000,500)),
    PORTAL("portal", "Межпространственный портал", "Последний рубеж",
            "Стабилизаторы сводят потоки энергии двух миров. Финальный проект объединяет всю цепочку.",
            0xffeb98eb, new Bill(10,10,10,8,8), new Bill(5000,5000,5000,2500,1000));

    public static final List<HubReactorChain> ALL = List.of(values());
    // Keep ordinals and archived runs readable even when progression beyond the reactor is disabled.
    public static boolean reactorOnly() { return true; }
    public final String key, title, purpose, description;
    public final int tint;
    private final Bill demo, full;

    HubReactorChain(String key, String title, String purpose, String description, int tint, Bill demo, Bill full) {
        this.key = key;
        this.title = title;
        this.purpose = purpose;
        this.description = description;
        this.tint = tint;
        this.demo = demo;
        this.full = full;
    }

    private record Bill(int iron, int copper, int steel, int circuit, int motor) {
        int count(Material mat) {
            return switch (mat) {
                case IRON -> iron;
                case COPPER -> copper;
                case STEEL -> steel;
                case CIRCUIT -> circuit;
                case MOTOR -> motor;
            };
        }
    }

    public int goal(Material mat, boolean small) {
        return this == REACTOR ? mat.goal(small) : (small ? demo : full).count(mat);
    }

    public int points(Material mat, boolean small, int amount) {
        return amount * 10_000 / goal(mat, small);
    }

    public HubReactorChain next() { return ordinal()+1 < ALL.size() ? ALL.get(ordinal()+1) : null; }
    public HubReactorChain previous() { return this == REACTOR ? null : ALL.get(ordinal()-1); }

    public enum State { COMPLETE, COLLECTING, PAUSED, READY, LOCKED }

    public State state(HubReactorChain current, boolean finished, boolean paused) {
        if (current == null) return this == REACTOR ? State.READY : State.LOCKED;
        if (ordinal() < current.ordinal() || this == current && finished) return State.COMPLETE;
        if (this == current) return paused ? State.PAUSED : State.COLLECTING;
        return finished && this == current.next() ? State.READY : State.LOCKED;
    }
}
