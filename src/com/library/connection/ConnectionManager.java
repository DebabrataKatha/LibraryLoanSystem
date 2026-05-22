package com.library.connection;

import java.sql.*;

/**
 * Manages Derby embedded database connections and schema initialization.
 * Singleton pattern ensures a single connection point throughout the application.
 */
public class ConnectionManager {

    private static final String DERBY_DRIVER    = "org.apache.derby.jdbc.EmbeddedDriver";
    private static final String DB_URL_CREATE   = "jdbc:derby:LibraryDB;create=true";
    private static final String DB_URL_SHUTDOWN = "jdbc:derby:LibraryDB;shutdown=true";

    private static ConnectionManager instance;
    private Connection connection;

    private ConnectionManager() {}

    public static synchronized ConnectionManager getInstance() {
        if (instance == null) instance = new ConnectionManager();
        return instance;
    }

    public Connection getConnection() throws SQLException {
        if (connection == null || connection.isClosed()) {
            try { Class.forName(DERBY_DRIVER); }
            catch (ClassNotFoundException e) {
                throw new RuntimeException("Derby driver not found. Add derby.jar to classpath.", e);
            }
            connection = DriverManager.getConnection(DB_URL_CREATE);
            System.out.println("[ConnectionManager] Connected to Derby: LibraryDB");
        }
        return connection;
    }

    public void initializeSchema() throws SQLException {
        Connection conn = getConnection();
        createTables(conn);
        createIndexes(conn);
        seedData(conn);
        System.out.println("[ConnectionManager] Schema initialized successfully.");
    }

    private void createTables(Connection conn) throws SQLException {
        if (!tableExists(conn, "MEMBERS")) {
            try (Statement st = conn.createStatement()) {
                st.execute("CREATE TABLE Members (" +
                    "MemberID INT NOT NULL GENERATED ALWAYS AS IDENTITY PRIMARY KEY," +
                    "Name VARCHAR(100) NOT NULL," +
                    "Email VARCHAR(150) NOT NULL UNIQUE," +
                    "Phone VARCHAR(20)," +
                    "ActiveLoans INT DEFAULT 0," +
                    "JoinDate DATE DEFAULT CURRENT_DATE)");
                System.out.println("  [Schema] Table 'Members' created.");
            }
        }
        if (!tableExists(conn, "BOOKS")) {
            try (Statement st = conn.createStatement()) {
                st.execute("CREATE TABLE Books (" +
                    "BookID INT NOT NULL GENERATED ALWAYS AS IDENTITY PRIMARY KEY," +
                    "Title VARCHAR(200) NOT NULL," +
                    "Author VARCHAR(100) NOT NULL," +
                    "ISBN VARCHAR(20) NOT NULL UNIQUE," +
                    "Available BOOLEAN DEFAULT TRUE," +
                    "AddedDate DATE DEFAULT CURRENT_DATE)");
                System.out.println("  [Schema] Table 'Books' created.");
            }
        }
        if (!tableExists(conn, "LOANS")) {
            try (Statement st = conn.createStatement()) {
                st.execute("CREATE TABLE Loans (" +
                    "LoanID INT NOT NULL GENERATED ALWAYS AS IDENTITY PRIMARY KEY," +
                    "MemberID INT NOT NULL REFERENCES Members(MemberID)," +
                    "BookID INT NOT NULL REFERENCES Books(BookID)," +
                    "LoanDate DATE DEFAULT CURRENT_DATE," +
                    "DueDate DATE NOT NULL," +
                    "ReturnDate DATE," +
                    "Status VARCHAR(20) DEFAULT 'ACTIVE' " +
                    "CHECK (Status IN ('ACTIVE','RETURNED','OVERDUE')))");
                System.out.println("  [Schema] Table 'Loans' created.");
            }
        }
    }

    private void createIndexes(Connection conn) throws SQLException {
        DatabaseMetaData meta = conn.getMetaData();
        createIndex(meta, conn, "IDX_BOOKS_ISBN",       "Books", "ISBN");
        createIndex(meta, conn, "IDX_LOANS_MEMBERID",   "Loans", "MemberID");
        createIndex(meta, conn, "IDX_LOANS_RETURNDATE", "Loans", "ReturnDate");
        createIndex(meta, conn, "IDX_LOANS_STATUS",     "Loans", "Status");
    }

    private void createIndex(DatabaseMetaData meta, Connection conn,
                              String idxName, String table, String col) throws SQLException {
        if (!indexExists(meta, table, idxName)) {
            try (Statement st = conn.createStatement()) {
                st.execute("CREATE INDEX " + idxName + " ON " + table + "(" + col + ")");
                System.out.println("  [Schema] Index '" + idxName + "' created.");
            }
        }
    }

    private void seedData(Connection conn) throws SQLException {
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM Members")) {
            rs.next();
            if (rs.getInt(1) > 0) return;
        }
        try (Statement st = conn.createStatement()) {
            st.execute("INSERT INTO Members(Name,Email,Phone) VALUES('Alice Johnson','alice@example.com','9000000001')");
            st.execute("INSERT INTO Members(Name,Email,Phone) VALUES('Bob Smith','bob@example.com','9000000002')");
            st.execute("INSERT INTO Members(Name,Email,Phone) VALUES('Carol White','carol@example.com','9000000003')");
            st.execute("INSERT INTO Books(Title,Author,ISBN) VALUES('Clean Code','Robert C. Martin','978-0132350884')");
            st.execute("INSERT INTO Books(Title,Author,ISBN) VALUES('The Pragmatic Programmer','Hunt & Thomas','978-0135957059')");
            st.execute("INSERT INTO Books(Title,Author,ISBN) VALUES('Design Patterns','GoF','978-0201633610')");
            st.execute("INSERT INTO Books(Title,Author,ISBN) VALUES('Effective Java','Joshua Bloch','978-0134685991')");
            st.execute("INSERT INTO Books(Title,Author,ISBN) VALUES('Introduction to Algorithms','CLRS','978-0262033848')");
            System.out.println("  [Schema] Seed data inserted.");
        }
    }

    private boolean tableExists(Connection conn, String name) throws SQLException {
        try (ResultSet rs = conn.getMetaData().getTables(null, "APP", name, new String[]{"TABLE"})) {
            return rs.next();
        }
    }

    private boolean indexExists(DatabaseMetaData meta, String table, String idxName) throws SQLException {
        try (ResultSet rs = meta.getIndexInfo(null, "APP", table.toUpperCase(), false, false)) {
            while (rs.next()) {
                if (idxName.equalsIgnoreCase(rs.getString("INDEX_NAME"))) return true;
            }
        } catch (SQLException ignored) {}
        return false;
    }

    public void shutdown() {
        try { if (connection != null && !connection.isClosed()) connection.close(); }
        catch (SQLException e) { System.err.println("Warning: " + e.getMessage()); }
        try { DriverManager.getConnection(DB_URL_SHUTDOWN); }
        catch (SQLException e) {
            if ("08006".equals(e.getSQLState()) || "XJ015".equals(e.getSQLState()))
                System.out.println("[ConnectionManager] Derby shut down cleanly.");
            else
                System.err.println("[ConnectionManager] Shutdown error: " + e.getMessage());
        }
    }
}
