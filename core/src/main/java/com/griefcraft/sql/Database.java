/*
 * Copyright 2011 Tyler Blair. All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without modification, are
 * permitted provided that the following conditions are met:
 *
 *    1. Redistributions of source code must retain the above copyright notice, this list of
 *       conditions and the following disclaimer.
 *
 *    2. Redistributions in binary form must reproduce the above copyright notice, this list
 *       of conditions and the following disclaimer in the documentation and/or other materials
 *       provided with the distribution.
 *
 * THIS SOFTWARE IS PROVIDED BY THE AUTHOR ''AS IS'' AND ANY EXPRESS OR IMPLIED
 * WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND
 * FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE AUTHOR OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR
 * CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON
 * ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS SOFTWARE, EVEN IF
 * ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 *
 * The views and conclusions contained in the software and documentation are those of the
 * authors and contributors and should not be interpreted as representing official policies,
 * either expressed or implied, of anybody else.
 */

package com.griefcraft.sql;


import com.griefcraft.lwc.LWC;
import com.griefcraft.scripting.ModuleException;
import com.griefcraft.util.Statistics;
import com.griefcraft.util.config.Configuration;
import com.griefcraft.util.locale.ServerLanguage;

import java.io.File;
import java.sql.Connection;
import java.sql.Driver;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.Map;
import java.util.Properties;
import java.util.Locale;

public abstract class Database {

    public enum Type {
        MySQL("mysql.jar"), //
        SQLite("sqlite.jar"), //
        NONE("nil"); //

        private String driver;

        Type(String driver) {
            this.driver = driver;
        }

        public String getDriver() {
            return driver;
        }

        /**
         * Match the given string to a database type
         *
         * @param str
         * @return
         */
        public static Type matchType(String str) {
            if (str == null) {
                // /lwc setup database without a value, and the config path both
                // feed this: equalsIgnoreCase(null) throws right here
                return null;
            }

            // MariaDB speaks the MySQL protocol, so it is handled by the MySQL adapter
            if (str.equalsIgnoreCase("mariadb")) {
                return MySQL;
            }

            for (Type type : values()) {
                if (type.toString().equalsIgnoreCase(str)) {
                    return type;
                }
            }

            return null;
        }

    }

    /**
     * The database engine being used for this connection
     */
    public Type currentType;

    /**
     * Store cached prepared statements.
     * <p/>
     * Since SQLite JDBC doesn't cache them.. we do it ourselves :S
     * <p/>
     * Shared by several threads: the flush thread in
     * {@link com.griefcraft.util.DatabaseThread} writes protections while the
     * main thread handles players, and the keepalive calls
     * {@link #openNewConnection()}, which clears the map. A plain HashMap let a
     * {@code get()} race a {@code put()} (a lost entry, or worse a miss that
     * hands out null to one of the 44 call sites) and a {@code clear()} race a
     * {@code containsKey()} (an "infinite loop" in the oldest HashMap
     * implementations, a broken table in newer ones). A ConcurrentHashMap
     * makes both operations safe; the statement returned for a given SQL is
     * still the same object, which is what the cache is for.
     */
    private final Map<String, PreparedStatement> statementCache =
            new java.util.concurrent.ConcurrentHashMap<String, PreparedStatement>();

    /**
     * The connection to the database
     */
    protected Connection connection = null;

    /**
     * The default database engine being used. This is set via config
     *
     * @default SQLite
     */
    public static Type DefaultType = Type.NONE;

    /**
     * If we are connected to sqlite
     */
    private boolean connected = false;

    /**
     * TRUE once the plugin has tried to start this database (see load()).
     * <p/>
     * {@code connected} is false both before the first connect and after the
     * connection was lost, and the keepalive thread is created in between. It
     * used to reconnect on that first window as well, which built a second
     * database next to the one the main thread was still connecting.
     */
    private volatile boolean started = false;

    /**
     * If the database has been loaded
     */
    protected boolean loaded = false;

    /**
     * The database prefix (only if we're using MySQL.)
     */
    protected String prefix = "";

    /**
     * If the high level statement cache should be used. If this is false, already cached statements are ignored.
     * <p/>
     * Volatile because {@link com.griefcraft.util.DatabaseThread} turns it off
     * for the duration of a flush (to get its own handles) while the statement
     * cache itself is shared by every thread: without it a reader is not
     * guaranteed to see either value, and a flush that missed the "off" write
     * reused a handle that another thread was executing.
     */
    private volatile boolean useStatementCache = true;

    /**
     * Use this connection instead of {@link #connect()}.
     * <p/>
     * For a database that is already open (the backup helpers open their own
     * handle), and for the tests that run a schema step against an in-memory
     * SQLite database.
     *
     * @param connection the connection to use
     */
    public void setConnection(Connection connection) {
        this.connection = connection;
    }

    /**
     * Set the table prefix.
     *
     * @param prefix the prefix every table name starts with
     */
    public void setPrefix(String prefix) {
        this.prefix = prefix == null ? "" : prefix;
    }

    public Database() {
        currentType = DefaultType;

        // getConfiguration() is null both before LWC is constructed and once it
        // has been destructed (the /lwc reload path builds temporary databases),
        // and reading the prefix is not worth a NullPointerException there
        LWC lwc = LWC.getInstance();
        Configuration configuration = lwc != null ? lwc.getConfiguration() : null;

        prefix = configuration != null ? configuration.getString("database.prefix", "") : "";

        if (prefix == null) {
            prefix = "";
        }
    }

    public Database(Type currentType) {
        this();
        this.currentType = currentType;
    }

    /**
     * Ping the database to keep the connection alive
     */
    public void pingDatabase() {
        if (connection == null) {
            // nothing to ping: bring the connection back instead of throwing a
            // NullPointerException at the keepalive
            reconnect();
            return;
        }

        Statement stmt = null;
        try {
            stmt = connection.createStatement();
            stmt.executeQuery("SELECT 1;");
            stmt.close();
        } catch (SQLException e) {
            // The driver does not reopen a closed connection by itself, so
            // logging the failure left the server without a database until it
            // was restarted. reconnect() is not enough here: the dead connection
            // is not reported as closed, so a new one has to be forced.
            log(ServerLanguage.message("database.ping.failed", e.getMessage()));
            openNewConnection();
        } finally {
            try {
                if (stmt != null) {
                    stmt.close();
                }
            } catch (SQLException e) { }
        }
    }

    /**
     * Set the value of auto commit
     *
     * @param autoCommit
     * @return TRUE if successful, FALSE if exception was thrown
     */
    public boolean setAutoCommit(boolean autoCommit) {
        // Only SQLException was caught, so a lost connection (connection left
        // null by close()) surfaced as a NullPointerException from here
        // instead of a database error (#752, #835).
        if (connection == null) {
            return false;
        }

        try {
            // Commit the database if we are setting auto commit back to true
            if (autoCommit) {
                connection.commit();
            }

            connection.setAutoCommit(autoCommit);
            return true;
        } catch (SQLException e) {
            printException(e);
            return false;
        }
    }

    /**
     * @return the table prefix
     */
    public String getPrefix() {
        return prefix;
    }

    /**
     * Print an exception to stdout
     *
     * @param exception
     */
    protected void printException(Exception exception) {
        throw new ModuleException(exception);
    }

    /**
     * Connect to MySQL
     *
     * @return if the connection was succesful
     */
    public synchronized boolean connect() throws Exception {
        if (connection != null) {
            return true;
        }

        if (currentType == null || currentType == Type.NONE) {
            log(ServerLanguage.message("startup.database.engine-invalid"));
            return false;
        }

        // The SQLite (org.xerial:sqlite-jdbc) and MySQL/MariaDB (com.mysql:mysql-connector-j)
        // drivers are bundled in the plugin jar, so they are always available,
        // even on a server without internet access.
        ClassLoader classLoader = Database.class.getClassLoader();

        // What class should we try to load?
        // Connector/J 8 lives in com.mysql.cj.jdbc; the old com.mysql.jdbc.Driver
        // shim prints a deprecation warning to stderr, so prefer the new one and
        // fall back to the legacy name for older/driver-replaced servers.
        String[] classNames;
        if (currentType == Type.MySQL) {
            classNames = new String[]{"com.mysql.cj.jdbc.Driver", "com.mysql.jdbc.Driver"};
        } else {
            classNames = new String[]{"org.sqlite.JDBC"};
        }

        // Load the driver class. Connector/J 8 declares "throws SQLException" on its
        // constructor, which newInstance() wraps into InstantiationException, so on
        // failure we fall back to the driver registered through the SPI.
        Driver driver = null;
        for (String className : classNames) {
            try {
                driver = (Driver) classLoader.loadClass(className).newInstance();
                break;
            } catch (ClassNotFoundException e) {
                // try the next class name
            } catch (InstantiationException e) {
                break;
            } catch (IllegalAccessException e) {
                break;
            }
        }

        if (driver == null) {
            // drivers bundled in the jar register themselves through META-INF/services
            try {
                driver = DriverManager.getDriver("jdbc:" + currentType.toString().toLowerCase(Locale.ROOT) + ":");
            } catch (SQLException e) {
                log(ServerLanguage.message("startup.database.driver-missing", currentType, e.getMessage()));
                return false;
            }
        }

        // Create the properties to pass to the driver
        Properties properties = new Properties();

        // if we're using mysql, append the database info
        if (currentType == Type.MySQL) {
            LWC lwc = LWC.getInstance();

            // the constructor already tolerates a missing configuration (an LWC
            // that was destructed, one being built); connect() is public API as
            // well, and dereferencing it here turned "connect to MySQL" into a
            // NullPointerException instead of a failed connection
            Configuration configuration = lwc != null ? lwc.getConfiguration() : null;

            properties.put("autoReconnect", "true");
            properties.put("user", configuration != null ? configuration.getString("database.username") : "");
            properties.put("password", configuration != null ? configuration.getString("database.password") : "");

            // Works for both MySQL and MariaDB servers
            properties.put("useUnicode", "true");
            properties.put("characterEncoding", "utf8");
            properties.put("useSSL", "false");
        }

        // Connect to the database
        try {
            connection = driver.connect("jdbc:" + currentType.toString().toLowerCase(Locale.ROOT) + ":" + getDatabasePath(), properties);
            connected = true;
            return true;
        } catch (SQLException e) {
            log(ServerLanguage.message("startup.database.connect-failed", currentType, e.getErrorCode(), e.getMessage()));

            if (e.getCause() != null) {
                log(ServerLanguage.message("startup.database.connect-cause", e.getCause().getMessage()));
            }
            return false;
        }
    }

    /**
     * Resolve the SQLite database file and make sure its folder exists.
     * <p/>
     * SQLite creates the file itself, but not the directory above it, so a
     * relative path such as <code>plugins/LWC/lwc.db</code> failed on a fresh
     * server whenever the folder had not been created yet. This keeps the
     * "local file by default" behaviour predictable without any configuration.
     *
     * @return the absolute path of the SQLite file
     */
    public String prepareSQLiteFile() {
        String defaultPath = new File(com.griefcraft.scripting.ModuleLoader.ROOT_PATH, "lwc.db").getAbsolutePath();
        String path = LWC.getInstance().getConfiguration().getString("database.path", defaultPath);

        if (path == null || path.trim().length() == 0) {
            path = defaultPath;
        }

        File file = new File(path).getAbsoluteFile();

        File parent = file.getParentFile();

        if (parent != null && !parent.exists() && !parent.mkdirs()) {
            log(ServerLanguage.message("startup.database.sqlite-folder", parent));
        }

        return file.getPath();
    }

    /**
     * Try to bring the connection back after it was lost.
     * <p/>
     * Nothing did this before: the keepalive in {@link com.griefcraft.util.DatabaseThread}
     * only logged "Keepalive packet (ping) failed!" and every following query
     * failed too, because the driver never re-establishes a connection on its
     * own once it is closed. The server lost its locks - permanently, until a
     * restart - while the plugin still reported itself as loaded.
     *
     * @return true if there is a usable connection afterwards
     */
    public boolean isStarted() {
        return started;
    }

    /**
     * Mark this database as started. Called once, right before the first
     * connect().
     */
    public void markStarted() {
        this.started = true;
    }

    public boolean reconnect() {
        try {
            if (connection != null && !connection.isClosed()) {
                return true;
            }
        } catch (SQLException e) {
            // treat an unreadable state as "needs reconnecting"
        }

        return openNewConnection();
    }

    /**
     * Throw the current connection away and open a new one.
     * <p/>
     * Needed after a query failed: a dropped MySQL connection is usually not
     * closed from the driver's point of view (isClosed() keeps answering false
     * for a dead socket until something else happens), so {@link #reconnect()}
     * found a "usable" connection, returned true and did nothing - the keepalive
     * then failed on every following pass and LWC never got its database back.
     *
     * @return true if there is a usable connection afterwards
     */
    public boolean openNewConnection() {
        log(ServerLanguage.message("database.connection.lost"));

        // statement handles belong to the dead connection and must not be reused
        statementCache.clear();

        try {
            if (connection != null) {
                connection.close();
            }
        } catch (Exception e) {
            // it is already broken, nothing to do about it
        }

        connection = null;
        connected = false;

        try {
            if (!connect()) {
                log(ServerLanguage.message("database.connection.reconnect-retry"));
                return false;
            }
        } catch (Exception e) {
            log(ServerLanguage.message("database.connection.reconnect-failed", e.getMessage()));
            return false;
        }

        log(ServerLanguage.message("database.connection.reconnected"));
        return true;
    }

    public void dispose() {
        statementCache.clear();

        try {
            if (connection != null) {
                connection.close();
            }
        } catch (SQLException e) {
            e.printStackTrace();
        }

        connection = null;

        // isConnected() drives the keepalive ping in DatabaseThread: leaving it
        // true after dispose() made the ping run against a connection that is
        // no longer there
        connected = false;
    }

    /**
     * Describe the SQLite engine that is actually in use.
     * <p/>
     * A 4.5.97 startup log said <code>near "DROP": syntax error</code> for
     * <code>ALTER TABLE ... DROP COLUMN</code>, which only an engine older than
     * 3.35 answers - yet this jar bundles sqlite-jdbc 3.36. Which engine was
     * loaded was simply not knowable from the log, and the honest answer had to
     * be guessed at. The engine version, the driver version and the jar the
     * driver class came from are all one call away, so print them.
     * <p/>
     * It also matters for its own sake: the server can put its own, older
     * <code>org.sqlite.JDBC</code> in front of the bundled one (the parent class
     * loader wins on 1.7.10), and then nothing behaves the way the dependency
     * list says.
     *
     * @return a line for the startup log
     */
    public String describeSQLiteEngine() {
        String engine;

        try {
            // SELECT sqlite_version() answers the library version of the loaded
            // driver - the only place it is visible without a native handle.
            // The Scalar helper answers null for that probe as well, so a
            // connection that is not open any more reports "unknown" instead of
            // taking the driver and the jar with it.
            engine = scalar("SELECT sqlite_version()");
        } catch (Exception e) {
            engine = null;
        }

        if (engine == null) {
            engine = "unknown";
        }

        String driver;

        try {
            // getImplementationVersion() is an attribute of the jar's manifest,
            // and a shaded or repackaged copy does not always carry one - a
            // server that substituted its own older driver answered null while
            // the origin below named sqlite-jdbc-3.7.2.jar, so the version was
            // right there in the same line and still printed as "unknown"
            driver = org.sqlite.JDBC.class.getPackage().getImplementationVersion();

            if (driver == null || driver.length() == 0) {
                driver = versionFromJarName(org.sqlite.JDBC.class);
            }
        } catch (Throwable e) {
            driver = null;
        }

        if (driver == null) {
            driver = "unknown";
        }

        String origin;

        try {
            java.security.CodeSource source = org.sqlite.JDBC.class.getProtectionDomain().getCodeSource();

            // The code source reports the raw URL path ("file:/C:/Users/%d0%90..."
            // on a Russian install), and the one line printed to tell an admin
            // what its own driver is called would print percent escapes instead
            // of the path. %XX escapes are decoded (a driver's folder is UTF-8
            // on every platform LWC runs on); the raw string keeps its separators
            // and its "jar!/class" entry exactly as the old code printed it,
            // so the entry cut in versionFromJarPath() is unaffected.
            origin = source == null || source.getLocation() == null ? "unknown"
                    : decodePath(source.getLocation().getPath());
        } catch (Throwable e) {
            origin = "unknown";
        }

        return ServerLanguage.message("startup.database.sqlite.engine", engine, driver, origin);
    }

    /**
     * Decode the %XX escapes in a code-source path without touching anything else.
     * <p/>
     * A 1.7.10 server can put its own older driver in front of the bundled one:
     * {@code CodeSource.getLocation()} then reports a jar under a folder whose
     * name is cyrillic ("C:/Users/Администратор/.../sqlite-jdbc-3.7.2.jar!/..."),
     * and {@code URL.getPath()} leaves that folder's bytes percent-encoded -
     * so the one line that is printed to tell an admin what its own driver is
     * called would print "%d0%90%d0%bc..." instead of the path. The class also
     * refuses to decode anything on its own, so the escapes are resolved here,
     * byte by byte, and everything else - including any literal {@code +} in a
     * folder name and the {@code "jar!/class"} entry - is left as it came.
     *
     * @param raw the raw path the code source reported
     * @return the same string with its percent escapes resolved
     */
    private static String decodePath(String raw) {
        if (raw == null || raw.indexOf('%') < 0) {
            return raw;
        }

        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        int i = 0;

        while (i < raw.length()) {
            char current = raw.charAt(i);

            if (current == '%' && i + 2 < raw.length()
                    && isHex(raw.charAt(i + 1)) && isHex(raw.charAt(i + 2))) {
                out.write(Integer.parseInt(raw.substring(i + 1, i + 3), 16));
                i += 3;
                continue;
            }

            // characters that arrived un-encoded are added as their UTF-8 bytes
            byte[] bytes = String.valueOf(current).getBytes(java.nio.charset.StandardCharsets.UTF_8);
            out.write(bytes, 0, bytes.length);
            i++;
        }

        return new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
    }

    private static boolean isHex(char c) {
        return (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
    }

    /**
     * The version the jar in the class path is named after.
     * <p/>
     * {@code sqlite-jdbc-3.36.0.3.jar} answers {@code 3.36.0.3}. Only used when
     * the manifest carries no implementation version, which is how a driver
     * that a 1.7.10 server put in front of the bundled one (from
     * {@code libraries/org/xerial/sqlite-jdbc/3.7.2/}) ends up as "unknown" in
     * the one line that was added to identify exactly that.
     *
     * @param type the driver class
     * @return the version, or null when the jar name carries none
     */
    private static String versionFromJarName(Class<?> type) {
        try {
            java.security.CodeSource source = type.getProtectionDomain().getCodeSource();

            if (source == null || source.getLocation() == null) {
                return null;
            }

            // decoded the same way as the origin line above: the raw code-source
            // string with its percent escapes resolved, so versionFromJarPath()
            // sees the path shape it already understands
            return versionFromJarPath(decodePath(source.getLocation().getPath()));
        } catch (Throwable e) {
            return null;
        }
    }

    /**
     * The version in a jar path, for {@link #versionFromJarName(Class)}.
     * <p/>
     * The path is percent-decoded by the caller: what reaches here is the path
     * the code source reports, with its escapes resolved ("file:/C:/Users/Администратор/...").
     *
     * @param path the location of the jar as the code source reports it, percent escapes resolved
     * @return the version, or null when the name carries none
     */
    static String versionFromJarPath(String path) {
        if (path == null) {
            return null;
        }

        try {
            // a code source is not always a plain jar URL: the driver that a
            // 1.7.10 server puts in front of the bundled one reports
            // "file:/.../sqlite-jdbc-3.7.2.jar!/org/sqlite/JDBC.class", and the
            // last path segment of THAT is "JDBC.class" - so the version was
            // "unknown" on the very line that printed the jar name next to it.
            // Cut the entry off first, then the folders.
            int entry = path.indexOf("!/");

            if (entry >= 0) {
                path = path.substring(0, entry);
            }

            // the last path segment, minus the ".jar"
            int slash = path.lastIndexOf('/');
            String name = slash < 0 ? path : path.substring(slash + 1);

            int jar = name.toLowerCase(Locale.ROOT).lastIndexOf(".jar");

            if (jar >= 0) {
                name = name.substring(0, jar);
            }

            // "sqlite-jdbc-3.7.2" -> "3.7.2": everything after the last dash
            // that is followed by a digit
            for (int index = name.length() - 1; index >= 0; index--) {
                char current = name.charAt(index);

                if (current == '-' && index + 1 < name.length()
                        && Character.isDigit(name.charAt(index + 1))) {
                    String version = name.substring(index + 1);

                    return version.length() == 0 ? null : version;
                }
            }

            return null;
        } catch (Throwable e) {
            return null;
        }
    }

    /**
     * Run a query that answers a single string.
     *
     * @param query the SQL
     * @return the first column of the first row, or null
     */
    private String scalar(String query) {
        Statement statement = null;
        ResultSet set = null;

        // the SQLite branch of connect() is the only caller, but connect() is
        // public API and this was reachable through it before the connection
        // existed: "connection.createStatement()" is then a NullPointerException,
        // not a SQLException, so it escaped the catch below
        if (connection == null) {
            return null;
        }

        try {
            statement = connection.createStatement();
            set = statement.executeQuery(query);

            return set.next() ? set.getString(1) : null;
        } catch (SQLException e) {
            return null;
        } finally {
            if (set != null) {
                try {
                    set.close();
                } catch (SQLException e) {
                }
            }

            if (statement != null) {
                try {
                    statement.close();
                } catch (SQLException e) {
                }
            }
        }
    }

    /**
     * @return the connection to the database
     */
    public Connection getConnection() {
        return connection;
    }

    /**
     * @return the path where the database file should be saved
     */
    public String getDatabasePath() {
        Configuration lwcConfiguration = LWC.getInstance().getConfiguration();

        if (currentType == Type.MySQL) {
            return "//" + describeHost(lwcConfiguration) + "/" + lwcConfiguration.getString("database.database");
        }

        return prepareSQLiteFile();
    }

    /**
     * The server and database an SQLite-only line would not describe.
     * <p/>
     * The startup log printed {@code startup.database.path.server} with
     * {@link #getDatabasePath()}, which answers the JDBC suffix
     * ({@code //host/database}), and the message itself was worded "local file:
     * %2%" - so a MySQL install was told it was using a local file whose name
     * was a JDBC URL.
     *
     * @return {@code host:port/database}
     */
    public String getServerPath() {
        Configuration lwcConfiguration = LWC.getInstance().getConfiguration();

        if (lwcConfiguration == null) {
            return "unknown";
        }

        String database = lwcConfiguration.getString("database.database", "");

        return describeHost(lwcConfiguration) + "/" + (database == null ? "" : database);
    }

    /**
     * The configured host, or {@code localhost}.
     * <p/>
     * The port is not a separate key: core.yml documents
     * {@code database.host: 'localhost:3307'} for a non-default one.
     */
    private static String describeHost(Configuration configuration) {
        String host = configuration == null ? null : configuration.getString("database.host", "localhost");

        if (host == null || host.length() == 0) {
            return "localhost";
        }

        return host;
    }

    /**
     * @return the database engine type
     */
    public Type getType() {
        return currentType;
    }

    /**
     * Load the database
     */
    public abstract void load();

    /**
     * Log a string to stdout
     *
     * @param str The string to log
     */
    public void log(String str) {
        LWC lwc = LWC.getInstance();

        if (lwc != null) {
            lwc.log(str);
            return;
        }

        // every caller of this is a failure path, and those are exactly the ones
        // that can run while LWC is being constructed or destroyed
        System.out.println("[LWC] " + str);
    }

    /**
     * Prepare a statement that is executed once and closed by the caller, out of
     * the statement cache.
     * <p/>
     * The cache hands out the same handle for the same SQL, and executing a
     * cached statement again closes the {@code ResultSet} of the previous
     * execution. That is fine for the usual "prepare, use, forget" call, but not
     * for the readers that walk a large cursor (the full protection scan of a
     * backup or a cleanup, see PhysDB.loadProtections()).
     *
     * @param sql the SQL to prepare
     * @return a statement that is not in the cache; the caller must close it
     */
    public PreparedStatement prepareUncached(String sql) {
        if (connection == null) {
            throw new IllegalStateException(ServerLanguage.message("database.not-connected.prepare"));
        }

        try {
            Statistics.addQuery();

            return connection.prepareStatement(sql);
        } catch (SQLException e) {
            throw new ModuleException(e);
        }
    }

    /**
     * Prepare a statement unless it's already cached (and if so, just return it)
     *
     * @param sql
     * @return
     */
    public PreparedStatement prepare(String sql) {
        return prepare(sql, false);
    }

    /**
     * Prepare a statement unless it's already cached (and if so, just return it)
     *
     * @param sql
     * @param returnGeneratedKeys
     * @return
     */
    public PreparedStatement prepare(String sql, boolean returnGeneratedKeys) {
        // Returning null here used to push the failure to the caller, and not
        // one of the 42 call sites checks the result: the server reported a
        // bare NullPointerException from deep inside the SQL layer instead of
        // "the database is not connected" (upstream #444 and friends). Fail
        // with something that says what actually happened.
        if (connection == null) {
            throw new IllegalStateException(ServerLanguage.message("database.not-connected.prepare"));
        }

        if (useStatementCache && !returnGeneratedKeys) {
            // only plain statements are cached: a statement opened with
            // RETURN_GENERATED_KEYS cannot be shared (saveHistory() reads the
            // keys of its own INSERT), and every one of them used to stay in the
            // cache for the life of the connection - on a busy server that is an
            // unbounded number of open server-side statements, i.e. "too many
            // connections"/memory growth in the driver.
            //
            // The flag is also not part of the key, so an INSERT prepared here
            // with RETURN_GENERATED_KEYS and then prepared again without it (or
            // the other way round) used to hand back the statement prepared with
            // the *other* flag, and getGeneratedKeys() then threw
            // "Generated keys not requested" - saveHistory() lost that History
            // row for good.
            PreparedStatement cached = statementCache.get(sql);

            if (cached != null) {
                Statistics.addQuery();
                return cached;
            }
        }

        try {
            PreparedStatement preparedStatement;

            if (returnGeneratedKeys) {
                preparedStatement = connection.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS);
            } else {
                preparedStatement = connection.prepareStatement(sql);

                if (useStatementCache) {
                    statementCache.put(sql, preparedStatement);
                }
            }

            Statistics.addQuery();

            return preparedStatement;
        } catch (SQLException e) {
            // Returning null here used to hand the failure straight to the
            // caller, and not one of the 44 call sites checks the result: on a
            // database whose connection had dropped, every query turned into a
            // bare NullPointerException from the next line instead of a
            // database error that says what happened.
            throw new ModuleException(e);
        }
    }

    /**
     * Add a column to a table
     *
     * @param table
     * @param column
     */
    public boolean addColumn(String table, String column, String type) {
        return executeUpdateNoException("ALTER TABLE " + table + " ADD " + column + " " + type);
    }

    /**
     * Add a column to a table, reporting why the ALTER was rejected.
     *
     * @param table
     * @param column
     * @param type
     * @return null when the column was added, the driver's reason otherwise
     */
    public String addColumnForStep(String table, String column, String type) {
        return executeUpdateForStep("ALTER TABLE " + table + " ADD " + column + " " + type);
    }

    /**
     * Add a column to a table
     *
     * @param table
     * @param column
     */
    public boolean dropColumn(String table, String column) {
        return executeUpdateNoException("ALTER TABLE " + table + " DROP COLUMN " + column);
    }

    /**
     * Drop a column from a table, reporting why the ALTER was rejected.
     * <p/>
     * A rejected DROP COLUMN is the one failure of step 4.0.0_5 that matters:
     * the rows are converted, the column stays, and the next start converts
     * them again. The reason (a locked database file, an index or a trigger
     * still using the column, a database user without ALTER rights) is exactly
     * what the admin needs and it used to be swallowed.
     *
     * @param table
     * @param column
     * @return null when the column is gone, the driver's reason otherwise
     */
    public String dropColumnForStep(String table, String column) {
        return executeUpdateForStep("ALTER TABLE " + table + " DROP COLUMN " + column);
    }

    /**
     * Rename a table
     *
     * @param table
     * @param newName
     */
    public boolean renameTable(String table, String newName) {
        return executeUpdateNoException("ALTER TABLE " + table + " RENAME TO " + newName);
    }

    /**
     * Drop a table
     *
     * @param table
     */
    public boolean dropTable(String table) {
        return executeUpdateNoException("DROP TABLE " + table);
    }

    /**
     * Execute an update, ignoring any exceptions
     *
     * @param query
     * @return true if an exception was thrown
     */
    public boolean executeUpdateNoException(String query) {
        return executeUpdateForStep(query) != null;
    }

    /**
     * Execute one of the statements a migration step is made of.
     * <p/>
     * The schema steps have to answer "this statement did not happen", and the
     * plain {@link #executeUpdateNoException(String)} answer is a boolean: the
     * driver's message was dropped on the floor. That is why a rejected
     * <code>ALTER TABLE ... DROP COLUMN</code> produced the log line "the
     * migration step 4.0.0_5 (flags column) was rejected; see the line above
     * for the reason" - and there was no line above, because nothing ever
     * printed it. The message is what an admin needs (a locked file, an index
     * on the column, a database user without ALTER rights), so it is returned
     * to the caller instead.
     *
     * @param query the statement
     * @return null when the statement was applied, the reason it was not otherwise
     */
    public String executeUpdateForStep(String query) {
        if (connection == null) {
            // used by the migrations, which run right after connecting; a
            // connection that is gone must come back as "this statement failed"
            // (the schema steps ignore that answer) and not as an
            // NullPointerException out of the middle of load()
            return ServerLanguage.message("database.not-connected.prepare");
        }

        Statement statement = null;

        try {
            statement = connection.createStatement();
            statement.executeUpdate(query);

            return null;
        } catch (SQLException e) {
            String reason = e.getMessage();

            return reason == null || reason.trim().isEmpty() ? e.getClass().getSimpleName() : reason;
        } finally {
            try {
                if (statement != null) {
                    statement.close();
                }
            } catch (SQLException e) {
            }
        }
    }

    /**
     * @return true if connected to the database
     */
    public boolean isConnected() {
        return connected;
    }

    /**
     * Returns true if the high level statement cache should be used. If this is false, already cached statements are ignored
     *
     * @return
     */
    public boolean useStatementCache() {
        return useStatementCache;
    }

    /**
     * Set if the high level statement cache should be used.
     *
     * @param useStatementCache
     * @return
     */
    public void setUseStatementCache(boolean useStatementCache) {
        this.useStatementCache = useStatementCache;
    }

}
