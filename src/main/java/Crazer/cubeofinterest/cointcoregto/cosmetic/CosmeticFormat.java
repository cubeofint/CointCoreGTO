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
        donor = donorLabel(donor, rights.prefix ? selected.prefix() : "", rights.prefixColor ? selected.prefixColor() : "");
        String nameColor = rights.nameColor && !selected.nameColor().isEmpty() ? selected.nameColor() : "f";
        return base + staffTag + donor + "§" + nameColor + name + "§r";
    }

    static String tabPrefix(String donorPrefix, CosmeticSelection selected, Rights rights) {
        String prefix = rights.prefix && CosmeticSelection.isTabLiteral(selected.prefix()) ? selected.prefix() : "";
        String donor = donorLabel(donorPrefix, prefix, rights.prefixColor ? selected.prefixColor() : "");
        String nameColor = rights.nameColor && !selected.nameColor().isEmpty() ? "&" + selected.nameColor() : "";
        if (donor.isBlank()) return nameColor;

        // TAB Forge also picks the scoreboard team's name color from the last style of tagprefix.
        String label = donor.stripTrailing().replace('§', '&');
        if (!label.endsWith("&r")) label += "&r";
        return label + nameColor + " ";
    }

    private static String donorLabel(String fallback, String prefix, String color) {
        if (!prefix.isEmpty()) {
            return "§" + (color.isEmpty() ? "f" : color) + "[" + prefix + "]§r ";
        }
        return color.isEmpty() || fallback.isEmpty() ? fallback : "§" + color + strip(fallback) + "§r ";
    }

    private static String strip(String text) {
        return text.replaceAll("(?i)§[0-9a-fk-or]", "").strip();
    }
}
