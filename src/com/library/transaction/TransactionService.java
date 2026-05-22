package com.library.transaction;

import com.library.connection.ConnectionManager;

import java.sql.*;

/**
 * Handles explicit transaction management: commit, rollback, and savepoints.
 * All data-modifying business operations should go through this service.
 */
public class TransactionService {

    private final ConnectionManager cm = ConnectionManager.getInstance();

    // -----------------------------------------------------------------------
    // Core multi-step loan operation with savepoint support
    // -----------------------------------------------------------------------

    /**
     * Processes a book loan for a member using a full ACID transaction.
     * Steps:
     *   1. Check book availability
     *   2. Mark book unavailable       <- SAVEPOINT sp_book
     *   3. Insert loan record          <- SAVEPOINT sp_loan
     *   4. Increment member ActiveLoans
     * If step 4 fails, partial rollback to sp_loan (loan insert reverted).
     * On any unrecoverable failure, full rollback.
     */
    public boolean processLoan(int bookId, int memberId) throws SQLException {
        Connection conn = cm.getConnection();
        conn.setAutoCommit(false);
        Savepoint spBook = null;
        Savepoint spLoan = null;

        try {
            // Step 1: Verify availability
            if (!isBookAvailable(conn, bookId)) {
                System.out.println("[Transaction] Book " + bookId + " is not available.");
                conn.rollback();
                return false;
            }

            // Step 2: Mark book unavailable
            spBook = conn.setSavepoint("sp_book");
            updateBookAvailability(conn, bookId, false);

            // Step 3: Insert loan record
            spLoan = conn.setSavepoint("sp_loan");
            insertLoan(conn, memberId, bookId);

            // Step 4: Increment member active loans
            incrementActiveLoans(conn, memberId);

            conn.commit();
            System.out.println("[Transaction] Loan processed successfully. Book=" + bookId + " Member=" + memberId);
            return true;

        } catch (SQLException e) {
            System.err.println("[Transaction] Failure during processLoan: " + e.getMessage());
            // If loan insert succeeded but member update failed, roll back to sp_loan
            if (spLoan != null) {
                try {
                    conn.rollback(spLoan);
                    System.out.println("[Transaction] Partial rollback to sp_loan.");
                } catch (SQLException re) {
                    System.err.println("[Transaction] Partial rollback failed: " + re.getMessage());
                }
            }
            conn.rollback();
            System.out.println("[Transaction] Full rollback executed.");
            return false;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    /**
     * Returns a book and updates loan status + member active count.
     */
    public boolean returnBook(int loanId) throws SQLException {
        Connection conn = cm.getConnection();
        conn.setAutoCommit(false);
        try {
            // Get loan details
            int[] details = getLoanDetails(conn, loanId);
            if (details == null) {
                System.out.println("[Transaction] Loan " + loanId + " not found or already returned.");
                conn.rollback();
                return false;
            }
            int memberId = details[0];
            int bookId   = details[1];

            // Update loan status
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE Loans SET Status='RETURNED', ReturnDate=CURRENT_DATE WHERE LoanID=?")) {
                ps.setInt(1, loanId);
                ps.executeUpdate();
            }

            // Restore book availability
            updateBookAvailability(conn, bookId, true);

            // Decrement member active loans
            try (PreparedStatement ps = conn.prepareStatement(
                    "UPDATE Members SET ActiveLoans = ActiveLoans - 1 WHERE MemberID=? AND ActiveLoans > 0")) {
                ps.setInt(1, memberId);
                ps.executeUpdate();
            }

            conn.commit();
            System.out.println("[Transaction] Book returned. LoanID=" + loanId);
            return true;
        } catch (SQLException e) {
            conn.rollback();
            System.err.println("[Transaction] Return failed, rolled back: " + e.getMessage());
            return false;
        } finally {
            conn.setAutoCommit(true);
        }
    }

    // -----------------------------------------------------------------------
    // Helpers
    // -----------------------------------------------------------------------

    private boolean isBookAvailable(Connection conn, int bookId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT Available FROM Books WHERE BookID=?")) {
            ps.setInt(1, bookId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() && rs.getBoolean("Available");
            }
        }
    }

    private void updateBookAvailability(Connection conn, int bookId, boolean available) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE Books SET Available=? WHERE BookID=?")) {
            ps.setBoolean(1, available);
            ps.setInt(2, bookId);
            ps.executeUpdate();
        }
    }

    private void insertLoan(Connection conn, int memberId, int bookId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO Loans(MemberID, BookID, DueDate) " +
                "VALUES(?, ?, CURRENT_DATE + 14)")) {
            ps.setInt(1, memberId);
            ps.setInt(2, bookId);
            ps.executeUpdate();
        }
    }

    private void incrementActiveLoans(Connection conn, int memberId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "UPDATE Members SET ActiveLoans = ActiveLoans + 1 WHERE MemberID=?")) {
            ps.setInt(1, memberId);
            int rows = ps.executeUpdate();
            if (rows == 0) throw new SQLException("Member " + memberId + " not found.");
        }
    }

    private int[] getLoanDetails(Connection conn, int loanId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT MemberID, BookID FROM Loans WHERE LoanID=? AND Status='ACTIVE'")) {
            ps.setInt(1, loanId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return null;
                return new int[]{rs.getInt("MemberID"), rs.getInt("BookID")};
            }
        }
    }

    /**
     * Demonstrates a constraint violation (duplicate ISBN) and confirms rollback integrity.
     */
    public void demonstrateConstraintViolation() throws SQLException {
        Connection conn = cm.getConnection();
        conn.setAutoCommit(false);
        System.out.println("\n[TransactionDemo] Attempting duplicate ISBN insert (should rollback)...");
        try {
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO Books(Title, Author, ISBN) VALUES(?, ?, ?)")) {
                ps.setString(1, "Fake Book");
                ps.setString(2, "Unknown");
                ps.setString(3, "978-0132350884"); // duplicate ISBN
                ps.executeUpdate();
            }
            conn.commit(); // should never reach here
        } catch (SQLException e) {
            conn.rollback();
            System.out.println("[TransactionDemo] Constraint violation caught. SQLState=" + e.getSQLState());
            System.out.println("[TransactionDemo] Rollback successful. Data integrity preserved.");
        } finally {
            conn.setAutoCommit(true);
        }
    }
}
