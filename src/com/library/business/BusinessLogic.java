package com.library.business;

import com.library.connection.ConnectionManager;

import java.sql.*;

/**
 * Handles all CRUD operations and queries for the Library Loan Management System.
 * Uses PreparedStatement exclusively for parameterized, injection-safe queries.
 */
public class BusinessLogic {

    private final ConnectionManager cm = ConnectionManager.getInstance();

    // -----------------------------------------------------------------------
    // Member operations
    // -----------------------------------------------------------------------

    public void registerMember(String name, String email, String phone) throws SQLException {
        Connection conn = cm.getConnection();
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO Members(Name, Email, Phone) VALUES(?, ?, ?)")) {
            ps.setString(1, name);
            ps.setString(2, email);
            ps.setString(3, phone);
            ps.executeUpdate();
            System.out.println("[Business] Member registered: " + name);
        }
    }

    public void listAllMembers() throws SQLException {
        Connection conn = cm.getConnection();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT MemberID, Name, Email, Phone, ActiveLoans, JoinDate FROM Members ORDER BY MemberID")) {
            System.out.println("\n" + line(70));
            System.out.printf("%-6s %-20s %-25s %-12s %-6s %-12s%n",
                    "ID", "Name", "Email", "Phone", "Loans", "Joined");
            System.out.println(line(70));
            while (rs.next()) {
                System.out.printf("%-6d %-20s %-25s %-12s %-6d %-12s%n",
                        rs.getInt("MemberID"), rs.getString("Name"),
                        rs.getString("Email"), rs.getString("Phone"),
                        rs.getInt("ActiveLoans"), rs.getDate("JoinDate"));
            }
            System.out.println(line(70));
        }
    }

    // -----------------------------------------------------------------------
    // Book operations
    // -----------------------------------------------------------------------

    public void addBook(String title, String author, String isbn) throws SQLException {
        Connection conn = cm.getConnection();
        try (PreparedStatement ps = conn.prepareStatement(
                "INSERT INTO Books(Title, Author, ISBN) VALUES(?, ?, ?)")) {
            ps.setString(1, title);
            ps.setString(2, author);
            ps.setString(3, isbn);
            ps.executeUpdate();
            System.out.println("[Business] Book added: " + title);
        }
    }

    public void listAllBooks() throws SQLException {
        Connection conn = cm.getConnection();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT BookID, Title, Author, ISBN, Available FROM Books ORDER BY BookID")) {
            System.out.println("\n" + line(80));
            System.out.printf("%-6s %-30s %-22s %-16s %-9s%n",
                    "ID", "Title", "Author", "ISBN", "Available");
            System.out.println(line(80));
            while (rs.next()) {
                System.out.printf("%-6d %-30s %-22s %-16s %-9s%n",
                        rs.getInt("BookID"),
                        truncate(rs.getString("Title"), 29),
                        truncate(rs.getString("Author"), 21),
                        rs.getString("ISBN"),
                        rs.getBoolean("Available") ? "YES" : "NO");
            }
            System.out.println(line(80));
        }
    }

    // -----------------------------------------------------------------------
    // Loan queries
    // -----------------------------------------------------------------------

    public void listActiveLoansByMember(int memberId) throws SQLException {
        Connection conn = cm.getConnection();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT L.LoanID, B.Title, L.LoanDate, L.DueDate " +
                "FROM Loans L JOIN Books B ON L.BookID = B.BookID " +
                "WHERE L.MemberID = ? AND L.Status = 'ACTIVE' ORDER BY L.DueDate")) {
            ps.setInt(1, memberId);
            try (ResultSet rs = ps.executeQuery()) {
                System.out.println("\n--- Active Loans for Member " + memberId + " ---");
                boolean found = false;
                while (rs.next()) {
                    found = true;
                    System.out.printf("LoanID=%-4d  Book=%-30s  Loaned=%-12s  Due=%-12s%n",
                            rs.getInt("LoanID"), rs.getString("Title"),
                            rs.getDate("LoanDate"), rs.getDate("DueDate"));
                }
                if (!found) System.out.println("  No active loans.");
            }
        }
    }

    public void listOverdueBooks() throws SQLException {
        Connection conn = cm.getConnection();
        try (PreparedStatement ps = conn.prepareStatement(
                "SELECT L.LoanID, M.Name, B.Title, L.DueDate " +
                "FROM Loans L " +
                "JOIN Members M ON L.MemberID = M.MemberID " +
                "JOIN Books B ON L.BookID = B.BookID " +
                "WHERE L.Status = 'ACTIVE' AND L.DueDate < CURRENT_DATE " +
                "ORDER BY L.DueDate")) {
            try (ResultSet rs = ps.executeQuery()) {
                System.out.println("\n--- Overdue Books ---");
                boolean found = false;
                while (rs.next()) {
                    found = true;
                    System.out.printf("LoanID=%-4d  Member=%-20s  Book=%-25s  DueDate=%-12s%n",
                            rs.getInt("LoanID"), rs.getString("Name"),
                            rs.getString("Title"), rs.getDate("DueDate"));
                }
                if (!found) System.out.println("  No overdue books.");
            }
        }
    }

    public void listAllLoans() throws SQLException {
        Connection conn = cm.getConnection();
        try (Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(
                     "SELECT L.LoanID, M.Name, B.Title, L.LoanDate, L.DueDate, L.ReturnDate, L.Status " +
                     "FROM Loans L " +
                     "JOIN Members M ON L.MemberID = M.MemberID " +
                     "JOIN Books B ON L.BookID = B.BookID " +
                     "ORDER BY L.LoanID")) {
            System.out.println("\n" + line(90));
            System.out.printf("%-6s %-18s %-25s %-12s %-12s %-12s %-9s%n",
                    "ID","Member","Book","Loaned","Due","Returned","Status");
            System.out.println(line(90));
            while (rs.next()) {
                System.out.printf("%-6d %-18s %-25s %-12s %-12s %-12s %-9s%n",
                        rs.getInt("LoanID"),
                        truncate(rs.getString("Name"), 17),
                        truncate(rs.getString("Title"), 24),
                        rs.getDate("LoanDate"),
                        rs.getDate("DueDate"),
                        rs.getDate("ReturnDate") != null ? rs.getDate("ReturnDate").toString() : "-",
                        rs.getString("Status"));
            }
            System.out.println(line(90));
        }
    }

    // -----------------------------------------------------------------------
    // Utilities
    // -----------------------------------------------------------------------

    private String truncate(String s, int max) {
        if (s == null) return "";
        return s.length() > max ? s.substring(0, max - 1) + "…" : s;
    }

    private String line(int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append('-');
        return sb.toString();
    }
}
