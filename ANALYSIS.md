# Analysis: Transaction Behavior & Performance Findings

## 1. Transaction Boundaries and Data Integrity

### Multi-Step Loan Operation

The `processLoan(bookId, memberId)` method demonstrates how ACID properties protect
data across four sequential database mutations:

1. Verify book availability (read)
2. Mark book unavailable (UPDATE Books)
3. Insert loan record (INSERT Loans)
4. Increment member's ActiveLoans counter (UPDATE Members)

**Without transactions**, a JVM crash between steps 3 and 4 would leave the database
in an inconsistent state: a loan record would exist, but the member's counter would
not reflect it — a silent corruption.

**With explicit transactions** (`setAutoCommit(false)` → `commit()`), all four mutations
are treated as a single atomic unit. If step 4 throws a `SQLException`, the entire
transaction is rolled back and the database is restored to its pre-call state.

### Savepoint Strategy

A nested savepoint (`sp_loan`) is established before the INSERT in step 3.
If only the member update (step 4) fails, the code can roll back to `sp_loan`,
reverting only the loan insertion while keeping earlier writes intact — a fine-grained
recovery strategy useful when partial work has value.

### Constraint Violations

When a duplicate ISBN insert is attempted, Derby throws `SQLState 23505` (unique
constraint violated). The catch block rolls back the transaction. A subsequent SELECT
confirms that no partial row was committed — demonstrating that Derby enforces
integrity even at the storage level, independently of application-level checks.

---

## 2. Why Certain JDBC Patterns Outperform Others

### Batch vs Individual Inserts

Each individual `executeUpdate()` call incurs a full round-trip to the Derby engine:
SQL parse → plan compilation → execution → disk I/O flush. For 10,000 records this
overhead dominates. `addBatch()` + `executeBatch()` groups records into a single
engine call, reducing parse/plan overhead by ~10,000× and allowing Derby to flush
pages in larger, sequential chunks. Typical speedup: **5–20×** for large datasets.

### Indexed vs Full-Table Scan

Derby's B-tree indexes allow point lookups in O(log n) time. A full-table scan on
`Loans` (Status = 'ACTIVE') must visit every row. As the table grows, the scan cost
grows linearly; the index cost stays nearly constant. The `IDX_LOANS_STATUS` index
directly addresses the overdue-book query pattern.

### PreparedStatement vs Statement

A `Statement` object re-parses and re-compiles SQL on every call. Derby's query
planner re-evaluates the access plan from scratch each time. A `PreparedStatement`
is compiled once; subsequent calls reuse the cached plan. For loops executing the
same parameterized query 200× times, `PreparedStatement` is consistently faster
(typically **2–5×**) and immune to SQL injection.

### Transaction Granularity

Each `commit()` triggers a synchronous write (fsync) to Derby's transaction log.
Committing once per INSERT means N fsyncs for N operations — disk I/O dominates.
Wrapping 100 inserts in a single transaction reduces fsyncs to 1, with a dramatic
reduction in wall-clock time (typically **10–50×** faster on spinning disks, **3–10×**
on SSDs). The trade-off: a failure before commit loses all 100 operations.

---

## 3. Trade-offs: Safety vs Raw Speed

| Concern | Safe Choice | Fast Choice | Trade-off |
|---------|-------------|-------------|-----------|
| Data integrity | Transaction per operation | Batch commit | Atomicity granularity |
| SQL injection | PreparedStatement | Statement (concat) | Security vs micro-latency |
| Insert throughput | Individual executeUpdate | addBatch/executeBatch | Code complexity |
| Durability | Frequent commits | Infrequent commits | Data loss window on crash |
| Query performance | Indexed lookups | — | Index maintenance overhead on writes |

**Recommended defaults for this system:**
- Always use `PreparedStatement` — safety and speed align here.
- Use batch inserts for bulk operations (seed data, imports).
- Commit per business transaction (processLoan, returnBook) — not per SQL statement.
- Maintain indexes on all foreign key columns and frequently filtered columns.
