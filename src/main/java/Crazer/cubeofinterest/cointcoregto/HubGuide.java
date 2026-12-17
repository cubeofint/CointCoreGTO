package Crazer.cubeofinterest.cointcoregto;

import java.util.List;

/** Briefings shared by the terminal and the FTB Quests chapter generator. Slots are persistent IDs. */
public enum HubGuide {
    ARRIVAL(0, "Прибытие", "Добро пожаловать на «Горизонт»", "minecraft:compass",
            "Вы в инженерной смене GregTech. Станция работает от резервных батарей. Чтобы вернуть питание, нам предстоит построить реактор «Аврора».",
            "Войдите на станцию. Открыть терминал снова можно командой /stationguide."),
    ARCHIVE(1, "Последние 4%", "Последние 4%", "minecraft:recovery_compass",
            "После аварии «Гелиоса» осталось 4% заряда. Чёрный ящик хранит записи экипажа. С каждым этапом стройки открывается новый фрагмент.",
            "Подойдите к табло «Чёрный ящик» у реактора. Осмотрите его правой кнопкой мыши."),
    PLANET(2, "Два контура", "По ту сторону Шва", "minecraft:ender_pearl",
            "Слева в зале прибытия лифт на Normal, справа на Expert. В глубоком контуре технологии дороже. Обе планеты снабжают одну станцию.",
            "Выберите один из лифтов и войдите на игровой сервер. Инвентари планет раздельные."),
    REPAIR(10, "Ремонт врат", "Восстановление портала", "minecraft:crying_obsidian",
            "После Сдвига врата молчат. С HV сдавайте детали своей эпохи Игорю Соколову на спавне своего контура. Для ремонта нужно 10 000 общих очков.",
            "У Инженера откройте «Ремонт врат». За каждое очко вы получите 1 глюон. Лидерам трёх лучших команд полагается ещё 1 000, 500 и 250 глюонов."),
    UMBRA(3, "Умбра", "Резонанс Умбры", "minecraft:amethyst_cluster",
            "После ремонта доберитесь до «Параллакса» на станции через /resonance warp. Оставьте свободный слот для кирки. ЛКМ по жиле начнёт серию.",
            "Попадите в ритм минимум 3 раза из 5. Нужен один зачтённый кристалл. Расписание и остаток смотрите в /resonance."),
    SMITH(4, "Камертон", "Собственный «Камертон»", "minecraft:anvil",
            "Осколки остаются у вас, а кристаллы сразу идут на стройку. За точные серии вы получите больше осколков. Опыт усиливает личную кирку.",
            "Соберите 6 осколков, вернитесь через /umbra return и выкуйте «Камертон» в кузнице /resonance forge."),
    PRESS(5, "Первый пресс", "Орбитальная промышленность", "cointcoregto:project_press",
            "На LuV сделайте контроллер орбитального пресса на верстаке. Откройте схему в EMI и соберите корпус с помощью Advanced Terminal.",
            "Нажмите ПКМ по собранному прессу. В нём создайте уплотнитель для плит высокой плотности."),
    ZENITH(6, "Зенит", "Орбитальный комплекс «Зенит»", "cointcoregto:project_zenith",
            "Для команды нужен один «Зенит». Встройте МЭ-приёмник в основание и подключите сеть. Отдельно стоящий приёмник грузы не отправляет.",
            "Нажмите ПКМ по контроллеру собранного «Зенита». Для новых тиров достраивайте ярусы башен."),
    CARGO(7, "Первая поставка", "Первый груз на орбиту", "cointcoregto:project_receiver",
            "В смете /project выберите нужный груз. Откройте МЭ-приёмник, задайте количество и подтвердите отправку. Вес ограничивает рейс, квота общая для команды.",
            "Отправьте груз через «Зенит». Шаг засчитается после подтверждения поставки. За рейсом следите в логистике."),
    BUILD(8, "Девять этапов", "Девять этапов «Авроры»", "cointcoregto:project/reactor_nucleus",
            "Смета каждого этапа включает грузы обеих планет и общую цель Умбры. В полном сезоне дроны строят по 5 минут в 00, 06, 12 и 18 часов МСК.",
            "Закройте вместе все девять смет от LuV до MAX. Прогресс поставок и монтаж можно проверить в /project."),
    LAUNCH(9, "Первый свет", "Возвращение света", "cointcoregto:project/confluence",
            "Последняя поставка завершает сбор материалов. При закреплённой площадке реактор ждёт окончания монтажа. Затем станция запускает ядро.",
            "Дождитесь завершения запуска. Повтор доступен через /project watch, голосование за бонусы через /project energy.");

    public static final List<HubGuide> ALL = List.of(values());
    public static final long CHAPTER = 0x484F52495A4F0000L;
    public final String label, title, icon, description, objective;
    public final int slot;

    HubGuide(int slot, String label, String title, String icon, String description, String objective) {
        this.slot = slot;
        this.label = label;
        this.title = title;
        this.icon = icon;
        this.description = description;
        this.objective = objective;
    }

    public int bit() { return 1 << slot; }
    public long questId() { return CHAPTER + 0x100 + slot; }
    public int tasks() { return this == BUILD ? 9 : 1; }
    public long taskId(int part) { return CHAPTER + 0x200 + slot * 16L + part; }

    public record Progress(int mask, int stages, boolean demo) {
        public static final Progress EMPTY = new Progress(0, 0, false);
        public Progress {
            if (mask < 0 || mask >= 1 << ALL.size() || stages < 0 || stages > 9)
                throw new IllegalArgumentException("Invalid Horizon guide");
        }
        public boolean done(HubGuide page) { return (mask & page.bit()) != 0; }
        public int count() { return Integer.bitCount(mask); }
        public boolean credited(HubGuide page, int part) {
            return page == BUILD ? stages > part : done(page);
        }
    }

    static Progress progress(int personal, int stages, boolean launched, boolean demo) {
        int mask = personal & ((BUILD.bit() - 1) | REPAIR.bit());
        if (stages == 9) mask |= BUILD.bit() | (launched ? LAUNCH.bit() : 0);
        return new Progress(mask, stages, demo);
    }
}
