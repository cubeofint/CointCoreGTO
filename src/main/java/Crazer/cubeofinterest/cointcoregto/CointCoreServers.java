package Crazer.cubeofinterest.cointcoregto;

import Crazer.cubeofinterest.cointcoregto.client.ClientHubLogin;

/** Address API used by the Coint_UI client menu. Both game profiles enter through the hub. */
public final class CointCoreServers {
    private CointCoreServers() {}

    public static String normal() {
        return hub();
    }

    public static String expert() {
        return hub();
    }

    public static String mirror() {
        return ClientHubLogin.lobbyAddress(true);
    }

    public static String hub() {
        return ClientHubLogin.lobbyAddress(false);
    }
}
