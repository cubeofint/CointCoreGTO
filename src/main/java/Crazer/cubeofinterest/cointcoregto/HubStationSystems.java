package Crazer.cubeofinterest.cointcoregto;

/** Station services use the installed course, never the material ledger or a player's preview. */
public final class HubStationSystems {
    public static final int RESERVE_PERCENT = 4;
    public static final int HALL = 1, DRONES = 2, BRIDGES = 3, RAIL = 4, BERTHS = 5,
            SHUTTLES = 6, TRAFFIC = 7, HEAVY = 8, DAWN = 9;
    public static final String RAIL_LOCKED = "Монорельс отключён · Нужны силовые линии UHV (этап 4)";
    private static final String[] SYSTEMS = {
            "Резерв " + RESERVE_PERCENT + "%", "Свет в зале прибытия", "Дроны и зарядные станции",
            "Мосты и жилое кольцо", "Монорельс", "Внешние доки", "Малые транспорты",
            "Орбитальное движение", "Тяжёлые корабли", "Аврора · Полное питание"
    };

    private HubStationSystems() {}

    public static String system(int stage) {
        return SYSTEMS[Math.max(0, Math.min(DAWN, stage))];
    }

    // Navigation sector numbers are stable geographical IDs, not progression indices.
    public static int lightsAt(int sector,float radius) {
        return switch (sector) {
            case 1 -> radius>=97 && radius<=157 ? HALL : BRIDGES;
            case 2 -> radius>=70 && radius<=126 ? BERTHS : BRIDGES;
            case 3, 4, 5, 6, 7, 8 -> BRIDGES;
            case 9 -> DAWN;
            default -> 0;
        };
    }

    public static boolean rail(int stage) { return stage >= RAIL; }
}
