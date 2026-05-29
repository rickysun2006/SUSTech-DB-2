# CS307 Project 2 — Presentation Guide (Round C)

## Quick Start

```bash
cd engine-project
chmod +x demo/run_demo.sh
./demo/run_demo.sh
```

Interactive CLI:

```bash
cd engine-project
mvn -q compile exec:java -Dexec.mainClass=edu.sustech.cs307.DBEntry
```

Data directory: `engine-project/CS307-DB/`

---

## Suggested Live Demo Flow (~6–8 min)

| Step | What to show | SQL / Command |
|------|----------------|---------------|
| 1 | DDL | `SHOW TABLES;` / `DESCRIBE t;` |
| 2 | 35 rows inserted | `SELECT count(*) FROM t;` |
| 3 | Filter + Project | `SELECT t.id, t.name FROM t WHERE t.age > 18;` |
| 3b | MAX / GROUP BY / ORDER BY | `SELECT t.age, max(t.gpa) FROM t GROUP BY t.age ORDER BY t.age;` |
| 3c | IN / EXISTS / ALTER | `WHERE t.id IN (...)` / `EXISTS (...)` / `ALTER TABLE t ADD COLUMN ...` |
| 4 | EXPLAIN | `EXPLAIN SELECT t.id, t.name FROM t WHERE t.age > 18;` |
| 5 | NL Join | `SELECT t.id, dept.dname FROM t JOIN dept ON t.id = dept.did;` |
| 6 | B+ Tree Index | `CREATE INDEX` → `SHOW INDEX` → `WHERE id = const` |
| 7 | UPDATE | `UPDATE t SET t.name = 'updated' WHERE t.id = 1;` |
| 8 | Transaction | `BEGIN` → `INSERT` → `SELECT` → `COMMIT` |
| 9 | ROLLBACK | `BEGIN` → `INSERT` → `ROLLBACK`（数据不保留） |

Full script: `demo/presentation.sql`

---

## Q&A Cheat Sheet

### SeqScan（全表扫描）

- **做什么**：按 page → slot（bitmap）顺序遍历表中所有记录。
- **代码路径**：`LogicalTableScanOperator` → `SeqScanOperator` → `RecordFileHandle`。
- **何时使用**：当前默认扫描方式；无索引优化时使用。
- **复杂度**：O(n)。

### Filter / WHERE

- **实现**：`FilterOperator` 包装子算子，对每行调用 `ExpressionEvaluator.evaluate()`。
- **支持**：`=`, `>`, `>=`, `<`, `<=`, `AND`, `OR`, `IN`, `NOT IN`, `EXISTS`, `NOT EXISTS`。
- **执行顺序**：Scan/Join → Filter → Project/Aggregate。

### IN / EXISTS 子查询

- **IN 常量列表**：解析 `ParenthesedExpressionList`，逐值比较。
- **IN 子查询**：内层全表扫描，收集第一列值后与外层比较。
- **EXISTS**：内层找到一行即返回 true；相关子查询用 `CorrelatedTuple` 合并外层/内层列。
- **NOT**：`InExpression.isNot()` 或 `NotExpression` 包装。
- **演示**：`SELECT t.id FROM t WHERE t.id IN (1, 3, 5);`

### ALTER TABLE

- **支持**：`ADD COLUMN`、`DROP COLUMN`（元数据 + record 文件宽度调整）。
- **DROP COLUMN**：自动删除该列上的索引。
- **演示**：`ALTER TABLE t ADD COLUMN remark char;` → `DESCRIBE t;` → `DROP COLUMN remark;`

### COUNT / MAX / MIN / GROUP BY / ORDER BY

- **实现**：`LogicalAggregateOperator` → `AggregateOperator`（HashMap 按 GROUP BY 键分组）；`LogicalSortOperator` → `SortOperator`（内存物化 + `ValueComparer` 排序）。
- **算子顺序**：Scan/Join → Filter → Aggregate → Sort（ORDER BY 在聚合之后）。
- **支持函数**：`COUNT(*)`、`MAX(col)`、`MIN(col)`。
- **演示**：`SELECT t.age, max(t.gpa) FROM t GROUP BY t.age ORDER BY t.age;`

### Nested Loop Join

- **算法**：外层每一行 × 内层每一行，生成候选 pair，再由 `FilterOperator` 应用 `ON` 条件。
- **代码**：`NestedLoopJoinOperator` + `JoinTuple`。
- **适用**：小表连接；实现简单。
- **演示**：`presentation.sql` 含 `t JOIN dept ON t.id = dept.did`。

### EXPLAIN

- **作用**：打印逻辑算子树，不执行查询。
- **典型输出**：
  ```
  ProjectOperator(...)
  LogicalFilterOperator(condition = t.age > 18)
  TableScanOperator(table = t)
  ```

### 事务 Snapshot

- **`BEGIN`**：`TransactionManager.begin()` 刷盘后将整个数据库目录复制到临时 snapshot。
- **`COMMIT`**：`persistRuntimeState()` 刷盘，删除 snapshot 与所有 savepoint。
- **`ROLLBACK`**：用 BEGIN 时的 snapshot 覆盖当前目录，恢复 meta 与页缓存。
- **`SAVEPOINT` / `ROLLBACK TO SAVEPOINT`**：每个 savepoint 再拍一次 snapshot；回滚到 savepoint 后该点仍有效。
- **答辩话术**：强调「目录级 snapshot + 栈式 savepoint」，并说明 `BufferPool.clearAllPages()` 避免脏页。

### B+ Tree 索引

- **结构**：多路平衡树；数据只在叶子；叶子链表支持范围扫描。
- **命令**：`CREATE INDEX idx ON t(col)`、`DROP INDEX idx`、`SHOW INDEX idx`（打印节点，如 `{[10, 20]}`）。
- **维护**：INSERT/UPDATE 时 `IndexManager` 自动更新 B+ 树。
- **查询优化**：`WHERE col = const` 时 `IndexScanOptimizer` 替换为 `IndexScanOperator`。

### 异常处理

- **统一类型**：`DBException` + `ExceptionTypes`。
- **典型场景**：表/列不存在、SQL 语法错误、不支持的操作。
- **CLI 行为**：捕获异常、打印 message、继续接受下一条 SQL。

---

## Presentation Checklist

- [ ] `./demo/run_demo.sh` 完整跑通
- [ ] 能解释 EXPLAIN 三层算子链
- [ ] 能画 NLJ 双重循环示意
- [ ] 能讲 SeqScan 的 page/slot 遍历
- [ ] 能讲 transaction snapshot 设计（begin/commit/rollback 意图）
- [ ] 准备 30+ 行测试数据说明（脚本已含 35 行）

---

## Test Commands

```bash
cd engine-project
mvn test -Dtest=PresentationDemoTest
```

If more features are restored (Index / GROUP BY / Transaction rollback), extend `demo/presentation.sql` accordingly.
