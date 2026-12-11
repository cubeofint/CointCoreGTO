package Crazer.cubeofinterest.cointcoregto;

import java.net.URI;

public record HubAzLinkSite(URI url, String key) {
    public static HubAzLinkSite find(String path) {
        try {
            Class<?> forge = Class.forName("com.azuriom.azlink.forge.AzLinkForgeMod");
            Object mod = forge.getMethod("instance").invoke(null);
            if (mod == null) return null;
            Object plugin = forge.getMethod("getPlugin").invoke(mod);
            if (plugin == null) return null;
            Object config = plugin.getClass().getMethod("getConfig").invoke(plugin);
            if (config == null) return null;
            String url = (String) config.getClass().getMethod("getSiteUrl").invoke(config);
            String key = (String) config.getClass().getMethod("getSiteKey").invoke(config);
            if (url == null || key == null || key.isBlank() || key.chars().anyMatch(Character::isISOControl)) return null;
            URI endpoint = URI.create(url.replaceAll("/+$", "") + path);
            String scheme = endpoint.getScheme();
            if (endpoint.getHost() != null && endpoint.getUserInfo() == null && endpoint.getQuery() == null
                    && endpoint.getFragment() == null && ("https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme))) {
                return new HubAzLinkSite(endpoint, key);
            }
        } catch (ReflectiveOperationException | IllegalArgumentException | LinkageError unavailable) {
            return null;
        }
        return null;
    }

    @Override
    public String toString() {
        return url.toString();
    }
}
