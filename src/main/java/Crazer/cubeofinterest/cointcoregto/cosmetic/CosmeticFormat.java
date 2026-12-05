package Crazer.cubeofinterest.cointcoregto.cosmetic;

/** Formatting separated from LP/world I/O so that losing an entitlement can be checked independently. */
public final class CosmeticFormat {
    private CosmeticFormat() {}

    public record Rights(boolean prefix, boolean prefixColor, boolean nameColor, boolean chatColor) {
        public static final Rights NONE = new Rights(false, false, false, false);
    }

    public static String identity(String rankPrefix, String staffTag, String name, String donorPrefix,
                                  CosmeticSelection selected, Rights rights) {
        String donor = donorPrefix == null ? "" : donorPrefix;
        String base = rankPrefix;
        // Only remove the configured donor label, never a staff/epoch prefix.
        if (!donor.isEmpty()) base = base.replace(donor, "");
        boolean custom = rights.prefix && !selected.prefix().isEmpty();
        if (custom) {
            String color = rights.prefixColor && !selected.prefixColor().isEmpty() ? selected.prefixColor() : "f";
            donor = "§" + color + "[" + selected.prefix() + "]§r ";
        } else if (rights.prefixColor && !selected.prefixColor().isEmpty() && !donor.isEmpty()) {
            donor = "§" + selected.prefixColor() + strip(donor) + "§r ";
        }
        String nameColor = rights.nameColor && !selected.nameColor().isEmpty() ? selected.nameColor() : "f";
        return base + staffTag + donor + "§" + nameColor + name + "§r";
    }

    private static String strip(String text) {
        return text.replaceAll("(?i)§[0-9a-fk-or]", "").strip();
    }
}
