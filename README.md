# Library Loan Management System

A complete **JDBC + Apache Derby** application demonstrating:
- Explicit transaction management (commit / rollback / savepoints)
- ACID compliance and constraint enforcement
- PreparedStatement best practices
- Empirical performance benchmarking of JDBC patterns

---

## Prerequisites

| Requirement | Version |
|-------------|---------|
| Java JDK    | 8 or higher |
| Eclipse IDE | 2021-12 or later (optional) |
| Apache Derby| 10.x (`derby.jar`, `derbytools.jar`) |

---

## Quick Setup

### Step 1 – Get Derby JARs

Download from https://db.apache.org/derby/derby_downloads.html  
Copy these two files into the `lib/` folder:
```
lib/derby.jar
lib/derbytools.jar
```

### Step 2 – Import into Eclipse

1. **File → Import → Existing Projects into Workspace**
2. Select the `LibraryLoanSystem` root folder
3. Eclipse auto-detects `.project` and `.classpath` — click **Finish**
4. The `lib/` folder entries are pre-configured in `.classpath`

### Step 3 – Run

Right-click `MainApp.java` → **Run As → Java Application**

The embedded `LibraryDB` folder is created automatically in the project root on first run.

---

## Command-Line Build (no Eclipse)

```bash
# Compile
javac -cp "lib/derby.jar:lib/derbytools.jar" \
      -d bin \
      src/com/library/**/*.java

# Run
java -cp "bin:lib/derby.jar:lib/derbytools.jar" \
     com.library.ui.MainApp
```
> On Windows replace `:` with `;` in classpath.

---

## Project Structure

```
LibraryLoanSystem/
├── .project                        Eclipse project descriptor
├── .classpath                      Eclipse build path (includes lib/)
├── README.md
├── ANALYSIS.md                     Transaction & performance analysis
├── lib/
│   ├── derby.jar                   ← you supply this
│   └── derbytools.jar              ← you supply this
├── reports/
│   └── performance_report.csv      Generated after benchmarks run
└── src/
    └── com/library/
        ├── connection/
        │   └── ConnectionManager.java   DB init, schema, lifecycle
        ├── transaction/
        │   └── TransactionService.java  commit/rollback/savepoint logic
        ├── business/
        │   └── BusinessLogic.java       CRUD, queries, display
        ├── benchmark/
        │   └── PerformanceEvaluator.java  Timing, batch vs individual, etc.
        └── ui/
            └── MainApp.java             CLI menu, orchestration
```

---

## Schema

```sql
Members  (MemberID PK, Name, Email UNIQUE, Phone, ActiveLoans, JoinDate)
Books    (BookID PK, Title, Author, ISBN UNIQUE, Available, AddedDate)
Loans    (LoanID PK, MemberID FK, BookID FK, LoanDate, DueDate, ReturnDate, Status)
```

Indexes: `IDX_BOOKS_ISBN`, `IDX_LOANS_MEMBERID`, `IDX_LOANS_RETURNDATE`, `IDX_LOANS_STATUS`

---

## Sample CLI Session

```
[1] Register Member
[2] List All Members
[3] Add Book
[4] List All Books
[5] Process Loan       ← ACID multi-step transaction
[6] Return Book
[7] Active Loans by Member
[8] Overdue Books
[9] All Loans
[10] Demo: Constraint Violation  ← shows rollback in action
[11] Run Performance Benchmarks  ← generates CSV report
[0] Exit
```

---

## Performance Benchmarks (Menu Option 11)

Four test suites are run, each 5× with averaged results:

| Test | What it compares |
|------|-----------------|
| Insert Strategy | `executeUpdate()` ×N vs `addBatch()` + `executeBatch()` |
| Query Strategy  | Full-table scan vs indexed point lookup |
| Statement Type  | `Statement` (string concat) vs `PreparedStatement` |
| Tx Granularity  | Per-operation commit vs single batched commit (100 ops) |

Results are printed to console and saved to `reports/performance_report.csv`.

---

## Derby Tips

- Database folder `LibraryDB/` is created in the working directory on first run.
- On exit the app calls `jdbc:derby:LibraryDB;shutdown=true` — this is normal; Derby always throws `SQLState 08006` on clean shutdown.
- To reset the database, delete the `LibraryDB/` folder and restart.
