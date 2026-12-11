package db;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * DBConnection — thread-safe JDBC connection helper with a lightweight connection pool.
 */
public class DBConnection {

    private static final String URL = "jdbc:mysql://localhost:3306/SIPAutomator?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";
    private static final String USERNAME = "root";
    private static final String PASSWORD = "dbms";

    private static final int MAX_POOL_SIZE = 10;
    private static final BlockingQueue<Connection> POOL = new ArrayBlockingQueue<>(MAX_POOL_SIZE);
    private static final AtomicInteger ACTIVE_CONNECTIONS = new AtomicInteger(0);

    // Acquire a pooled MySQL Connection; calling close() returns it to the pool.
    public static Connection getConnection() throws SQLException {
        Connection physical = POOL.poll();
        while (physical != null) {
            if (isUsable(physical)) {
                ACTIVE_CONNECTIONS.incrementAndGet();
                return wrapConnection(physical);
            }
            closeQuietly(physical);
            physical = POOL.poll();
        }

        physical = DriverManager.getConnection(URL, USERNAME, PASSWORD);
        ACTIVE_CONNECTIONS.incrementAndGet();
        return wrapConnection(physical);
    }

    private static Connection wrapConnection(Connection physical) {
        final boolean[] returned = {false};
        return (Connection) Proxy.newProxyInstance(
                DBConnection.class.getClassLoader(),
                new Class<?>[]{Connection.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if ("close".equals(name) && (args == null || args.length == 0)) {
                        if (!returned[0]) {
                            returned[0] = true;
                            releaseConnection(physical);
                        }
                        return null;
                    }
                    if ("isClosed".equals(name) && (args == null || args.length == 0)) {
                        return returned[0] || physical.isClosed();
                    }
                    if (returned[0]) {
                        throw new SQLException("Connection has already been closed.");
                    }
                    try {
                        return method.invoke(physical, args);
                    } catch (InvocationTargetException e) {
                        throw e.getCause();
                    }
                }
        );
    }

    private static void releaseConnection(Connection physical) {
        ACTIVE_CONNECTIONS.updateAndGet(c -> Math.max(0, c - 1));
        try {
            if (!physical.isClosed()) {
                if (!physical.getAutoCommit()) {
                    physical.rollback();
                    physical.setAutoCommit(true);
                }
                if (POOL.offer(physical)) {
                    return;
                }
            }
        } catch (SQLException ignored) {
        }
        closeQuietly(physical);
    }

    private static boolean isUsable(Connection conn) {
        try {
            return conn != null && !conn.isClosed() && conn.isValid(1);
        } catch (SQLException e) {
            return false;
        }
    }

    private static void closeQuietly(Connection conn) {
        if (conn != null) {
            try {
                conn.close();
            } catch (SQLException ignored) {
            }
        }
    }

    // Close a Connection explicitly (returns pooled proxy to pool)
    public static void closeConnection(Connection conn) {
        if (conn != null) {
            try {
                conn.close();
            } catch (SQLException e) {
                System.err.println("Error closing connection: " + e.getMessage());
            }
        }
    }

    // Close all idle physical connections in the pool on application shutdown
    public static void shutdownPool() {
        Connection conn;
        while ((conn = POOL.poll()) != null) {
            closeQuietly(conn);
        }
    }

    public static String getPoolStatus() {
        return String.format("Pool[active=%d, idle=%d, max=%d]",
                ACTIVE_CONNECTIONS.get(), POOL.size(), MAX_POOL_SIZE);
    }

    // Quick connectivity check using try-with-resources
    public static boolean testConnection() {
        try (Connection conn = getConnection()) {
            return conn != null && !conn.isClosed();
        } catch (SQLException e) {
            System.err.println("MySQL connection failed: " + e.getMessage());
            return false;
        }
    }
}
