package db;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;

/**
 * DBConnection — simple JDBC connection helper using DriverManager.
 */
public class DBConnection {

    private static final String URL = "jdbc:mysql://localhost:3306/SIPAutomator?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC";
    private static final String USERNAME = "root";
    private static final String PASSWORD = "Mango#River84!Cloud";

    // Open and return a MySQL Connection using url, username, and password
    public static Connection getConnection() throws SQLException {
        return DriverManager.getConnection(URL, USERNAME, PASSWORD);
    }

    // Close a Connection explicitly
    public static void closeConnection(Connection conn) {
        if (conn != null) {
            try {
                conn.close();
            } catch (SQLException e) {
                System.err.println("Error closing connection: " + e.getMessage());
            }
        }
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
