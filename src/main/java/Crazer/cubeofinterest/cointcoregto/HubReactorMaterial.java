package Crazer.cubeofinterest.cointcoregto;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.regex.Pattern;

/** Items retain their historical IDs. A fluid and a block can have identical registry names. */
public record HubReactorMaterial(String id, String tag, int normal, int expert, int weight,
                                 int phaseIndex, int minTier) {
    // Keep individual ME manifests small and all row indices within a signed packet byte.
    public static final int LIMIT = 12;
    public static final int TOTAL_LIMIT = 9 * LIMIT;
    public static final int MAX_WEIGHT = 1_048_576;
    // Virtual line in both projections of a phase. Never an inventory or ME item.
    public static final String RESONANCE = "cointcoregto:project/umbra_resonance";
    public boolean resonance() { return RESONANCE.equals(id); }
    // Also used by the lite hub, which does not load the game-node Zenith classes.
    public static int maxWeight(int tier) {
        return switch (tier) {
            case -1, 0 -> 1_024;
            case 1 -> 4_096;
            case 2 -> 8_192;
            case 3 -> 16_384;
            case 4 -> 32_768;
            case 5 -> 65_536;
            case 6 -> 131_072;
            case 7 -> 262_144;
            case 8 -> MAX_WEIGHT;
            default -> throw new IllegalArgumentException("Неизвестный ярус «Зенита»");
        };
    }
    public static final String DENSE_IRON = "cointcoregto:project/dense_iron",
            DENSE_COPPER = "cointcoregto:project/dense_copper", DENSE_STEEL = "cointcoregto:project/dense_steel";
    private static final Pattern KEY = Pattern.compile("[a-z0-9._-]+:[a-z0-9_./-]+");
    private static final Pattern QUANTITY = Pattern.compile("([0-9]+(?:[.,][0-9]+)?)([kKкКmMмМ]?)");
    public static final String STEEL = "gtceu:steel_plate", OTHER_STEEL = "ad_astra:steel_plate";

    public HubReactorMaterial(String id, String tag, int normal, int expert) {
        this(id, tag, normal, expert, defaultWeight(id));
    }
    public HubReactorMaterial(String id, String tag, int normal, int expert, int weight) {
        this(id, tag, normal, expert, weight, -1, -1);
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
        if (phaseIndex < -1 || phaseIndex >= 9 || (phaseIndex < 0) != (minTier < 0))
            throw new IllegalArgumentException("Выберите этап и минимальный ярус «Зенита»");
        if (weight<1 || weight>maxWeight(minTier))
            throw new IllegalArgumentException("Вес от 1 до "+maxWeight(minTier)+" за штуку или 1 000 мБ");
        if (id.length()>126 && phaseIndex>=0 && phaseIndex!=HubReactorPhase.of(id).ordinal())
            throw new IllegalArgumentException("ID ресурса в этом этапе не должен превышать 126 символов");
    }

    public HubReactorPhase phase() {
        return phaseIndex<0 ? HubReactorPhase.of(id) : HubReactorPhase.ALL.get(phaseIndex);
    }

    // The existing VARCHAR(128) stores the v4 key for a resource's original phase.
    // A repeat in another phase has its own receipt, quota, score and refund identity.
    // '#' is not a valid registry character, so a scoped key cannot alias a legacy ID.
    public String ledgerKey() {
        return phaseIndex<0 || phaseIndex==HubReactorPhase.of(id).ordinal() ? id : phaseIndex+"#"+id;
    }
    static String ledgerResource(String key) {
        return key.length()>2 && key.length()<=128 && key.charAt(1)=='#'
                && key.charAt(0)>='0' && key.charAt(0)<='8' ? key.substring(2) : key;
    }

    public static boolean valid(String key) { return key.length()<=128 && KEY.matcher(key).matches(); }

    private static final String FLUID = "fluid@";
    public static boolean liquid(String key) { return key.startsWith(FLUID); }
    public static String fluid(String id) { return FLUID + id; }
    public static String registryId(String key) { return liquid(key) ? key.substring(FLUID.length()) : key; }
    public boolean liquid() { return liquid(id); }
    public boolean requiresZenith() { return minTier>=0 || liquid() || projectComponent(id); }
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
        if (resonance()) return "Кристаллы Умбры";
        String display = HubReactorCargo.label(id);
        if (display != null) return display;
        if (liquid()) return registryId(id)+" · мБ";
        // The lightweight hub has no registry entries for the game nodes' project items.
        for (var phase:HubReactorPhase.ALL) if (phase.component.equals(id)) return phase.itemName;
        for (var m: HubReactorPlan.Material.values()) if (id.equals(m.ids.get(0))) return m.label;
        return id;
    }

    static List<HubReactorMaterial> check(List<HubReactorMaterial> rows) {
        if (rows.stream().anyMatch(row -> row.phaseIndex>=0))
            throw new IllegalArgumentException("Сметы этапов доступны только для «Авроры»");
        return checkUnique(rows);
    }

    static List<HubReactorMaterial> checkUnique(List<HubReactorMaterial> rows) {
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
        for (int i=0;i<rows.size();i++) if (rows.get(i).ledgerKey().equals(id)) return i;
        if (OTHER_STEEL.equals(id)) return index(rows,STEEL);
        return -1;
    }

    public static int weight(int i,int size) { return (i+1)*50000/size-i*50000/size; }
}
