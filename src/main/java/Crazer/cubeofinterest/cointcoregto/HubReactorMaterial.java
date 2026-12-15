package Crazer.cubeofinterest.cointcoregto;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.regex.Pattern;

/** Items retain their historical IDs. A fluid and a block can have identical registry names. */
public record HubReactorMaterial(String id, String tag, int normal, int expert, int weight) {
    // Even 9 full manifests with maximum-length IDs and tags fit a Forge serverbound packet.
    public static final int LIMIT = 12;
    public static final int MAX_WEIGHT = 1_024;
    public static final String DENSE_IRON = "cointcoregto:project/dense_iron",
            DENSE_COPPER = "cointcoregto:project/dense_copper", DENSE_STEEL = "cointcoregto:project/dense_steel";
    private static final Pattern KEY = Pattern.compile("[a-z0-9._-]+:[a-z0-9_./-]+");
    private static final Pattern QUANTITY = Pattern.compile("([0-9]+(?:[.,][0-9]+)?)([kKкКmMмМ]?)");
    public static final String STEEL = "gtceu:steel_plate", OTHER_STEEL = "ad_astra:steel_plate";

    public HubReactorMaterial(String id, String tag, int normal, int expert) {
        this(id, tag, normal, expert, defaultWeight(id));
    }

    /** Whole units per item or per 1,000 mB. Also used for pre-weight saves. */
    public static int defaultWeight(String id) {
        return switch (id) {
            case DENSE_IRON, DENSE_COPPER, DENSE_STEEL -> 8;
            default -> projectComponent(id) && id.endsWith("_nucleus") ? 64 : 1;
        };
    }

    public HubReactorMaterial {
        if (!resource(id) || !tag.isEmpty() && (liquid(id) || !valid(tag)))
            throw new IllegalArgumentException("Проверьте ID ресурса и тег");
        if (normal<1 || expert<1 || normal>HubReactorRules.CAP || expert>HubReactorRules.CAP)
            throw new IllegalArgumentException("Количество от 1 до 50M на сервер");
        if (weight<1 || weight>MAX_WEIGHT)
            throw new IllegalArgumentException("Вес от 1 до "+MAX_WEIGHT+" за штуку или 1 000 мБ");
    }

    public static boolean valid(String key) { return key.length()<=128 && KEY.matcher(key).matches(); }

    private static final String FLUID = "fluid@";
    public static boolean liquid(String key) { return key.startsWith(FLUID); }
    public static String fluid(String id) { return FLUID + id; }
    public static String registryId(String key) { return liquid(key) ? key.substring(FLUID.length()) : key; }
    public boolean liquid() { return liquid(id); }
    public boolean requiresZenith() { return liquid() || projectComponent(id); }
    static boolean projectComponent(String item) { return item.startsWith("cointcoregto:project/"); }
    public static boolean resource(String key) {
        return key.length()<=128 && valid(registryId(key)) && !key.equals("minecraft:air")
                && !key.equals(fluid("minecraft:empty"));
    }

    public static int quantity(String input) {
        var match=QUANTITY.matcher(input.strip());
        if (input.length()<=24 && match.matches()) {
            int scale=switch (match.group(2)) {
                case "" -> 0;
                case "k","K","к","К" -> 3;
                default -> 6;
            };
            try {
                int n=new BigDecimal(match.group(1).replace(',','.')).movePointRight(scale).intValueExact();
                if (n>=1 && n<=HubReactorRules.CAP) return n;
            } catch (ArithmeticException ignored) {}
        }
        throw new IllegalArgumentException("Введите целое число от 1 до 50M, например 250K или 1,5M");
    }

    public int goal(int side) { return side==0 ? normal : expert; }
    public boolean sameItem(HubReactorMaterial other) { return id.equals(other.id) && tag.equals(other.tag); }
    public String label() {
        if (liquid()) return registryId(id)+" · мБ";
        // The lightweight hub has no registry entries for the game nodes' project items.
        if (id.equals(DENSE_IRON)) return "Железная плита высокой плотности";
        if (id.equals(DENSE_COPPER)) return "Медная плита высокой плотности";
        if (id.equals(DENSE_STEEL)) return "Стальная плита высокой плотности";
        for (var phase:HubReactorPhase.ALL) if (phase.component.equals(id)) return phase.itemName;
        for (var m: HubReactorPlan.Material.values()) if (id.equals(m.ids.get(0))) return m.label;
        return id;
    }

    static List<HubReactorMaterial> check(List<HubReactorMaterial> rows) {
        if (rows.isEmpty() || rows.size()>LIMIT) throw new IllegalArgumentException("Нужно от 1 до "+LIMIT+" материалов");
        var items=new HashSet<String>();
        var tags=new HashSet<String>();
        for (var row:rows) {
            if (!items.add(row.id) || !row.tag.isEmpty() && !tags.add(row.tag))
                throw new IllegalArgumentException("Предмет или тег уже есть в этом списке");
        }
        // Existing receipts use either steel ID. Keep their meaning unambiguous.
        if (items.contains(STEEL) && items.contains(OTHER_STEEL))
            throw new IllegalArgumentException("Стальные пластины уже учтены как аналоги");
        return List.copyOf(rows);
    }

    static int index(List<HubReactorMaterial> rows, String id) {
        for (int i=0;i<rows.size();i++) if (rows.get(i).id.equals(id)) return i;
        if (OTHER_STEEL.equals(id)) return index(rows,STEEL);
        return -1;
    }

    public static int weight(int i,int size) { return (i+1)*50000/size-i*50000/size; }
}
