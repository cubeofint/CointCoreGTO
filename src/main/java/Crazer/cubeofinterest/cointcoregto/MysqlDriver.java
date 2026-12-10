package Crazer.cubeofinterest.cointcoregto;

import java.sql.SQLException;

final class MysqlDriver {
    private static final String SHADED = "crazer.cubeofinterest.cointcoregto.shadow.mysql.cj.jdbc.Driver";
    private static final String DEVELOPMENT = "com.mysql.cj.jdbc.Driver";
    private static boolean loaded;

    private MysqlDriver() {}

    static synchronized void ensureLoaded() throws SQLException {
        if (loaded) return;
        try {
            try {
                Class.forName(SHADED);
            } catch (ClassNotFoundException unavailable) {
                Class.forName(DEVELOPMENT);
            }
            loaded = true;
        } catch (ClassNotFoundException unavailable) {
            throw new SQLException("MySQL JDBC driver was not found in CointCoreGTO", unavailable);
        }
    }
}
