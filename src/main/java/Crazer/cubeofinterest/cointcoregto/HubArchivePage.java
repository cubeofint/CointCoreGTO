package Crazer.cubeofinterest.cointcoregto;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Stable keys for the public archive. Only literal strings are editable, never routes or objectives. */
public enum HubArchivePage {
    CREW(Map.of(
            Field.TAB,"Экипаж", Field.SOURCE,"Диспетчер   /   Начало вахты",
            Field.TITLE,"С возвращением, инженер",
            Field.FIRST,"Я Диспетчер станции «Горизонт». Вы вахтовый инженер GregTech. Вместе мы чинили и заправляли корабли «Одиссеи» — каравана, на котором люди покинули свой дом.",
            Field.SECOND,"Узнаёте свои руки? В этом архиве я храню ваш слепок. К началу вахты я заново собрал вас по нему, вернул вам память и всё, что вы умели.",
            Field.CAPTION,"Вахтовый инженер")),
    SHIFT(Map.of(
            Field.TAB,"Сдвиг", Field.SOURCE,"Журнал аварии   /   17 циклов назад",
            Field.TITLE,"Как погасло солнце",
            Field.FIRST,"Караван шёл по свету маяков через Шов, разлом в пространстве. Шов дрогнул один раз. Этого хватило, чтобы вырвать реактор «Гелиос» из энергосистемы станции.",
            Field.SECOND,"Наш маяк погас. В батареях осталось 4% заряда. Я всё ещё вызываю корабли. Ответа нет. Что вызвало Сдвиг? Возможно, ответ есть в чёрном ящике «Гелиоса».",
            Field.CAPTION,"Шов   /   Обрыв передачи")),
    REACTOR(Map.of(
            Field.TAB,"Аврора", Field.SOURCE,"Энергосистема   /   Проект смены",
            Field.TITLE,"Вернуть свет маяку",
            Field.FIRST,"Где-то за Швом экипажи всё ещё могут искать дорогу домой. Чтобы они снова увидели наш маяк, нам нужен новый реактор. Мы назвали его «Аврора».",
            Field.SECOND,"От фундамента до запуска — девять этапов. С каждым из них на станцию возвращается питание. Сначала загорается свет в зале прибытия, затем оживают дроны и монорельс.",
            Field.CAPTION,"Чертёж «Авроры»   /   LuV — MAX",
            Field.LAUNCHED,"Мы прошли все девять этапов. «Аврора» запущена, маяк снова светит. Имена тех, кто помог вернуть станции питание, хранятся на стене инженеров.")),
    WORLDS(Map.of(
            Field.TAB,"Два контура", Field.SOURCE,"Снабжение   /   Зал прибытия",
            Field.TITLE,"Две планеты, одна стройка",
            Field.FIRST,"Слева лифт на Normal. В ближнем контуре много ресурсов. Справа лифт на Expert. В глубоком контуре сырья меньше, а технологии обходятся дороже.",
            Field.SECOND,"Выберите планету и постройте там завод. С LuV отправляйте грузы через «Зенит». Инвентари у планет разные, а в доках «Горизонта» мы ждём поставок с обеих.",
            Field.CAPTION,"Маршруты грузов «Зенита»")),
    UMBRA(Map.of(
            Field.TAB,"Умбра", Field.SOURCE,"Врата   /   Параллакс",
            Field.TITLE,"Кристаллы за Швом",
            Field.FIRST,"На каждом этапе «Авроры» нужны кристаллы Умбры. Путь к жилам ведёт через общие врата «Параллакс» на станции. Во время резонанса бейте по жиле в такт.",
            Field.SECOND,"Для ремонта врат обеим планетам нужно набрать вместе 10 000 очков. Начиная с HV, приносите детали своей эпохи Игорю Соколову на спавн своей планеты. Выберите «Ремонт врат».",
            Field.CAPTION,"Врата «Параллакс»   /   Схема",
            Field.REPAIRED,"Обе смены уже восстановили врата. Узнать время резонанса можно через /resonance. На станции команда /resonance warp перенесёт вас к вратам.",
            Field.DEMO,"В демо ремонт не требуется. Врата открывает администратор. Оставьте свободное место на панели быстрого доступа для «Камертона».")),
    HALL(Map.of(
            Field.HEADER,"Архив станции",
            Field.STATION,"ГОРИЗОНТ",
            Field.SIGN_FIRST,"АРХИВ",
            Field.SIGN_SECOND,"СТАНЦИИ",
            Field.PROMPT,"ПКМ   /   Открыть",
            Field.HINT,"Листайте стрелками или колесом мыши",
            Field.ARRIVAL,"Горизонт · Слева от входа — архив станции (ПКМ). Дорожка ведёт к «Авроре».   /   Обучение — /stationguide   /   Смета — /project",
            Field.FINALE,"Горизонт · Стена инженеров   /   Архив «Гелиоса» — /helios"));

    public static final List<HubArchivePage> RECORDS=List.of(CREW,SHIFT,REACTOR,WORLDS,UMBRA);
    public final Map<Field,String> defaults;
    public final List<Field> fields;
    HubArchivePage(Map<Field,String> values) {
        defaults=values;
        fields=values.keySet().stream().sorted().toList();
    }

    public enum Field {
        TAB("Вкладка",20), SOURCE("Источник",58), TITLE("Заголовок",44),
        FIRST("Первый абзац",310,true), SECOND("Второй абзац",310,true), CAPTION("Подпись",44),
        LAUNCHED("После запуска",310,true), REPAIRED("После ремонта",310,true), DEMO("В демо",310,true),
        HEADER("Название архива",26), STATION("Станция",14),
        SIGN_FIRST("Экран · верх",12), SIGN_SECOND("Экран · низ",16), PROMPT("Подсказка ПКМ",26),
        HINT("Листание",56), ARRIVAL("Прибытие",220), FINALE("После запуска",220);

        public final String label;
        public final int limit;
        public final boolean paragraph;
        Field(String label,int limit) { this(label,limit,false); }
        Field(String label,int limit,boolean paragraph) { this.label=label; this.limit=limit; this.paragraph=paragraph; }

        public boolean valid(String value) {
            if (value==null || value.length()>limit || value.isBlank()) return false;
            int lines=1;
            for (int i=0;i<value.length();) {
                int cp=value.codePointAt(i);
                i+=Character.charCount(cp);
                if (cp=='\n' && paragraph && ++lines<=3) continue;
                if (Character.isISOControl(cp) || Character.getType(cp)==Character.SURROGATE
                        || cp=='§' || cp==0x2028 || cp==0x2029 || Character.getType(cp)==Character.FORMAT) return false;
            }
            return true;
        }
    }

    public String text(Map<Field,String> changes,Field key) {
        return changes.getOrDefault(key,defaults.get(key));
    }

    public Field second(HubGuide.Progress state) {
        if (state!=null && this==REACTOR && state.done(HubGuide.LAUNCH)) return Field.LAUNCHED;
        if (state!=null && this==UMBRA) {
            if (state.demo()) return Field.DEMO;
            if (state.done(HubGuide.REPAIR)) return Field.REPAIRED;
        }
        return Field.SECOND;
    }

    /** A reset removes the override so later updates can supply new defaults. */
    public Map<Field,String> overrides(Map<Field,String> changes) {
        var kept=new EnumMap<Field,String>(Field.class);
        changes.forEach((key,value)->{
            if (!defaults.containsKey(key) || !key.valid(value)) throw new IllegalArgumentException("Invalid archive field");
            if (!value.equals(defaults.get(key))) kept.put(key,value);
        });
        return Map.copyOf(kept);
    }
}
