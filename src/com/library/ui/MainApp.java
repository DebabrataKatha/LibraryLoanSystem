package com.library.ui;

import com.library.benchmark.PerformanceEvaluator;
import com.library.business.BusinessLogic;
import com.library.connection.ConnectionManager;
import com.library.transaction.TransactionService;

import java.sql.SQLException;
import java.util.Scanner;

/**
 * Entry point: CLI menu orchestrating all system features.
 */
public class MainApp {

    private static final ConnectionManager  cm     = ConnectionManager.getInstance();
    private static final BusinessLogic      bl     = new BusinessLogic();
    private static final TransactionService ts     = new TransactionService();
    private static final PerformanceEvaluator pe   = new PerformanceEvaluator();
    private static final Scanner            sc     = new Scanner(System.in);

    public static void main(String[] args) {
        System.out.println("╔══════════════════════════════════════════╗");
        System.out.println("║   Library Loan Management System (JDBC)  ║");
        System.out.println("║       Apache Derby — ACID Transactions   ║");
        System.out.println("╚══════════════════════════════════════════╝");

        try {
            cm.initializeSchema();
            mainLoop();
        } catch (SQLException e) {
            System.err.println("Fatal DB error: " + e.getMessage());
            e.printStackTrace();
        } finally {
            System.out.println("\nShutting down...");
            cm.shutdown();
        }
    }

    // -----------------------------------------------------------------------
    // Main menu loop
    // -----------------------------------------------------------------------

    private static void mainLoop() throws SQLException {
        boolean running = true;
        while (running) {
            printMenu();
            String choice = sc.nextLine().trim();
            switch (choice) {
                case "1":  registerMember();          break;
                case "2":  bl.listAllMembers();       break;
                case "3":  addBook();                 break;
                case "4":  bl.listAllBooks();         break;
                case "5":  processLoan();             break;
                case "6":  returnBook();              break;
                case "7":  queryLoansByMember();      break;
                case "8":  bl.listOverdueBooks();     break;
                case "9":  bl.listAllLoans();         break;
                case "10": ts.demonstrateConstraintViolation(); break;
                case "11": pe.runAll();               break;
                case "0":  running = false;           break;
                default:   System.out.println("Invalid option. Please try again.");
            }
        }
        System.out.println("Goodbye!");
    }

    private static void printMenu() {
        System.out.println("\n┌─────────────────────────────────────┐");
        System.out.println("│            MAIN MENU                │");
        System.out.println("├─────────────────────────────────────┤");
        System.out.println("│  Members                            │");
        System.out.println("│  [1] Register Member                │");
        System.out.println("│  [2] List All Members               │");
        System.out.println("│                                     │");
        System.out.println("│  Books                              │");
        System.out.println("│  [3] Add Book                       │");
        System.out.println("│  [4] List All Books                 │");
        System.out.println("│                                     │");
        System.out.println("│  Loans                              │");
        System.out.println("│  [5] Process Loan                   │");
        System.out.println("│  [6] Return Book                    │");
        System.out.println("│  [7] Active Loans by Member         │");
        System.out.println("│  [8] Overdue Books                  │");
        System.out.println("│  [9] All Loans                      │");
        System.out.println("│                                     │");
        System.out.println("│  Demos                              │");
        System.out.println("│  [10] Demo: Constraint Violation    │");
        System.out.println("│  [11] Run Performance Benchmarks    │");
        System.out.println("│                                     │");
        System.out.println("│  [0] Exit                           │");
        System.out.println("└─────────────────────────────────────┘");
        System.out.print("Choice: ");
    }

    // -----------------------------------------------------------------------
    // Input helpers
    // -----------------------------------------------------------------------

    private static void registerMember() throws SQLException {
        System.out.print("Name  : "); String name  = sc.nextLine().trim();
        System.out.print("Email : "); String email = sc.nextLine().trim();
        System.out.print("Phone : "); String phone = sc.nextLine().trim();
        bl.registerMember(name, email, phone);
    }

    private static void addBook() throws SQLException {
        System.out.print("Title  : "); String title  = sc.nextLine().trim();
        System.out.print("Author : "); String author = sc.nextLine().trim();
        System.out.print("ISBN   : "); String isbn   = sc.nextLine().trim();
        bl.addBook(title, author, isbn);
    }

    private static void processLoan() throws SQLException {
        System.out.print("Member ID : "); int memberId = readInt();
        System.out.print("Book ID   : "); int bookId   = readInt();
        ts.processLoan(bookId, memberId);
    }

    private static void returnBook() throws SQLException {
        System.out.print("Loan ID : "); int loanId = readInt();
        ts.returnBook(loanId);
    }

    private static void queryLoansByMember() throws SQLException {
        System.out.print("Member ID : "); int memberId = readInt();
        bl.listActiveLoansByMember(memberId);
    }

    private static int readInt() {
        try {
            return Integer.parseInt(sc.nextLine().trim());
        } catch (NumberFormatException e) {
            System.out.println("Invalid number. Defaulting to 0.");
            return 0;
        }
    }
}
