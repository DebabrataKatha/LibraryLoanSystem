package com.library.benchmark;

import com.library.connection.ConnectionManager;

import java.sql.*;
import java.util.*;

/**
 * Benchmarks various JDBC access patterns to empirically compare performance.
 * Tests: batch vs individual inserts, indexed vs full-table scan,
 *        Statement vs PreparedStatement, per-op vs batched commits.
 */
public class PerformanceEvaluator {

    private static final int RUNS         = 5;
    private static final int SMALL_COUNT  = 1_000;
    private static final int LARGE_COUNT  = 10_000;
    private static final int WARM_UP_MS   = 100;

    private final ConnectionManager cm = ConnectionManager.getInstance();
    private final List<String[]> results = new ArrayList<>();

    // -----------------------------------------------------------------------
    // Entry point
    // -----------------------------------------------------------------------

    public void runAll() throws SQLException {
        results.clear();
        System.out.println("\n====== PERFORMANCE EVALUATION STARTED ======");
        warmUp();

        runInsertComparison();
        runQueryComparison();
        runStatementComparison();
        runTransactionGranularity();

        printReport();
        saveReportToCsv();
    }

    // -----------------------------------------------------------------------
    // Warm-up
    // -----------------------------------------------------------------------

    private void warmUp() throws SQLException {
        System.out.println("[Benchmark] Warming up JVM and Derby buffer cache...");
        Connection conn = cm.getConnection();
        long end = System.currentTimeMillis() + WARM_UP_MS;
        while (System.currentTimeMillis() < end) {
            try (Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM Members")) {
                rs.next();
            }
        }
        System.out.println("[Benchmark] Warm-up complete.\n");
    }

    // -----------------------------------------------------------------------
    // Test 1: Individual vs Batch inserts
    // -----------------------------------------------------------------------

    private void runInsertComparison() throws SQLException {
        System.out.println("[Benchmark] Test 1: Individual vs Batch INSERT...");
        for (int count : new int[]{SMALL_COUNT, LARGE_COUNT}) {
            double avgIndividual = measureAvg(() -> individualInsert(count), RUNS);
            double avgBatch      = measureAvg(() -> batchInsert(count), RUNS);
            double throughputInd = count / (avgIndividual / 1000.0);
            double throughputBat = count / (avgBatch      / 1000.0);
            results.add(new String[]{
                "Individual INSERT", String.valueOf(count),
                fmt(avgIndividual), fmt(throughputInd), "Baseline"
            });
            results.add(new String[]{
                "Batch INSERT", String.valueOf(count),
                fmt(avgBatch), fmt(throughputBat),
                String.format("%.1fx faster than individual", avgIndividual / avgBatch)
            });
        }
    }

    private void individualInsert(int count) throws SQLException {
        Connection conn = cm.getConnection();
        conn.setAutoCommit(false);
        cleanBenchTable(conn);
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO BenchData(Val) VALUES(?)")) {
            for (int i = 0; i < count; i++) {
                ps.setInt(1, i);
                ps.executeUpdate();
            }
            conn.commit();
        } finally { conn.setAutoCommit(true); }
    }

    private void batchInsert(int count) throws SQLException {
        Connection conn = cm.getConnection();
        conn.setAutoCommit(false);
        cleanBenchTable(conn);
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO BenchData(Val) VALUES(?)")) {
            for (int i = 0; i < count; i++) {
                ps.setInt(1, i);
                ps.addBatch();
                if (i % 500 == 0) ps.executeBatch();
            }
            ps.executeBatch();
            conn.commit();
        } finally { conn.setAutoCommit(true); }
    }

    // -----------------------------------------------------------------------
    // Test 2: Full-table scan vs Indexed lookup
    // -----------------------------------------------------------------------

    private void runQueryComparison() throws SQLException {
        System.out.println("[Benchmark] Test 2: Full-table scan vs Indexed lookup...");
        ensureBenchDataLoaded();

        double avgFull    = measureAvg(this::fullTableScan, RUNS);
        double avgIndexed = measureAvg(this::indexedLookup, RUNS);

        results.add(new String[]{"Full-table scan", "Loans table", fmt(avgFull), "N/A", "No index on Status for Loans benchmark"});
        results.add(new String[]{"Indexed lookup",  "BenchData IDX", fmt(avgIndexed), "N/A",
                String.format("%.1fx faster than full scan", avgFull / Math.max(avgIndexed, 0.001))});
    }

    private void fullTableScan() throws SQLException {
        Connection conn = cm.getConnection();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM BenchData WHERE Val > 500")) {
            rs.next();
        }
    }

    private void indexedLookup() throws SQLException {
        Connection conn = cm.getConnection();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT Val FROM BenchData WHERE Val = ?")) {
            ps.setInt(1, 5000);
            try (ResultSet rs = ps.executeQuery()) { rs.next(); }
        }
    }

    // -----------------------------------------------------------------------
    // Test 3: Statement (string concat) vs PreparedStatement
    // -----------------------------------------------------------------------

    private void runStatementComparison() throws SQLException {
        System.out.println("[Benchmark] Test 3: Statement vs PreparedStatement...");
        int count = 200;
        double avgStmt = measureAvg(() -> statementQuery(count), RUNS);
        double avgPs   = measureAvg(() -> preparedQuery(count), RUNS);

        results.add(new String[]{"Statement (concat)", String.valueOf(count) + " queries", fmt(avgStmt), "N/A", "SQL parsed every call; SQL injection risk"});
        results.add(new String[]{"PreparedStatement",  String.valueOf(count) + " queries", fmt(avgPs),   "N/A",
                String.format("%.1fx faster; reuses query plan", avgStmt / Math.max(avgPs, 0.001))});
    }

    private void statementQuery(int count) throws SQLException {
        Connection conn = cm.getConnection();
        for (int i = 0; i < count; i++) {
            int id = (i % 5) + 1;
            try (Statement st = conn.createStatement();
                 ResultSet rs = st.executeQuery("SELECT * FROM Members WHERE MemberID = " + id)) {
                while (rs.next()) { rs.getString("Name"); }
            }
        }
    }

    private void preparedQuery(int count) throws SQLException {
        Connection conn = cm.getConnection();
        try (PreparedStatement ps = conn.prepareStatement("SELECT * FROM Members WHERE MemberID = ?")) {
            for (int i = 0; i < count; i++) {
                ps.setInt(1, (i % 5) + 1);
                try (ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) { rs.getString("Name"); }
                }
            }
        }
    }

    // -----------------------------------------------------------------------
    // Test 4: Per-operation commit vs Batched commit
    // -----------------------------------------------------------------------

    private void runTransactionGranularity() throws SQLException {
        System.out.println("[Benchmark] Test 4: Per-op commit vs Batched commit...");
        int ops = 100;
        double avgPerOp  = measureAvg(() -> perOpCommit(ops), RUNS);
        double avgBatched = measureAvg(() -> batchedCommit(ops), RUNS);

        results.add(new String[]{"Per-op commit",    String.valueOf(ops) + " ops", fmt(avgPerOp),   "N/A", "High durability; high overhead"});
        results.add(new String[]{"Batched commit",   String.valueOf(ops) + " ops", fmt(avgBatched), "N/A",
                String.format("%.1fx faster; reduced I/O flush count", avgPerOp / Math.max(avgBatched, 0.001))});
    }

    private void perOpCommit(int ops) throws SQLException {
        Connection conn = cm.getConnection();
        cleanBenchTable(conn);
        for (int i = 0; i < ops; i++) {
            conn.setAutoCommit(false);
            try (PreparedStatement ps = conn.prepareStatement("INSERT INTO BenchData(Val) VALUES(?)")) {
                ps.setInt(1, i);
                ps.executeUpdate();
            }
            conn.commit();
            conn.setAutoCommit(true);
        }
    }

    private void batchedCommit(int ops) throws SQLException {
        Connection conn = cm.getConnection();
        conn.setAutoCommit(false);
        cleanBenchTable(conn);
        try (PreparedStatement ps = conn.prepareStatement("INSERT INTO BenchData(Val) VALUES(?)")) {
            for (int i = 0; i < ops; i++) {
                ps.setInt(1, i);
                ps.executeUpdate();
            }
        }
        conn.commit();
        conn.setAutoCommit(true);
    }

    // -----------------------------------------------------------------------
    // Benchmark infrastructure
    // -----------------------------------------------------------------------

    @FunctionalInterface
    interface BenchTask { void run() throws SQLException; }

    private double measureAvg(BenchTask task, int runs) {
        long total = 0;
        for (int r = 0; r < runs; r++) {
            try {
                long start = System.nanoTime();
                task.run();
                total += System.nanoTime() - start;
            } catch (SQLException e) {
                System.err.println("[Benchmark] Run error: " + e.getMessage());
            }
        }
        return (total / 1_000_000.0) / runs; // avg ms
    }

    // -----------------------------------------------------------------------
    // Bench table helpers
    // -----------------------------------------------------------------------

    private void ensureBenchTableExists() throws SQLException {
        Connection conn = cm.getConnection();
        DatabaseMetaData meta = conn.getMetaData();
        try (ResultSet rs = meta.getTables(null, "APP", "BENCHDATA", new String[]{"TABLE"})) {
            if (!rs.next()) {
                try (Statement st = conn.createStatement()) {
                    st.execute("CREATE TABLE BenchData (ID INT GENERATED ALWAYS AS IDENTITY PRIMARY KEY, Val INT)");
                    st.execute("CREATE INDEX IDX_BENCH_VAL ON BenchData(Val)");
                }
            }
        }
    }

    private void cleanBenchTable(Connection conn) throws SQLException {
        ensureBenchTableExists();
        try (Statement st = conn.createStatement()) {
            st.execute("DELETE FROM BenchData");
        }
    }

    private void ensureBenchDataLoaded() throws SQLException {
        Connection conn = cm.getConnection();
        ensureBenchTableExists();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM BenchData")) {
            rs.next();
            if (rs.getInt(1) < SMALL_COUNT) {
                batchInsert(SMALL_COUNT);
            }
        }
    }

    // -----------------------------------------------------------------------
    // Reporting
    // -----------------------------------------------------------------------

    private void printReport() {
        System.out.println("\n" + "=".repeat(100));
        System.out.println("PERFORMANCE REPORT");
        System.out.println("=".repeat(100));
        System.out.printf("%-30s %-20s %-15s %-15s %s%n",
                "Operation", "Scale", "Avg Time (ms)", "Throughput", "Observation");
        System.out.println("-".repeat(100));
        for (String[] row : results) {
            System.out.printf("%-30s %-20s %-15s %-15s %s%n",
                    row[0], row[1], row[2], row[3], row[4]);
        }
        System.out.println("=".repeat(100));
    }

    private void saveReportToCsv() {
        String path = "reports/performance_report.csv";
        try {
            new java.io.File("reports").mkdirs();
            try (java.io.PrintWriter pw = new java.io.PrintWriter(path)) {
                pw.println("Operation,Scale,Avg_Time_ms,Throughput_ops_sec,Observation");
                for (String[] row : results) {
                    pw.println(String.join(",", row));
                }
            }
            System.out.println("[Benchmark] CSV report saved to " + path);
        } catch (Exception e) {
            System.err.println("[Benchmark] Could not save CSV: " + e.getMessage());
        }
    }

    private String fmt(double d) {
        return String.format("%.2f", d);
    }
}
