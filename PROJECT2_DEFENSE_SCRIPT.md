# Project 2 答辩脚本（完全对齐 CS307-spring26-Project2.pdf）

> **主文档**：**§4 逐步脚本** — 每一步下面附 **问/答段落**（可直接口述，非一句话带过）。  
> **进程序/灌数**：先看 **§0**，再按 **§4 步骤 0→15** 现场演示。

---

## 目录

0. [从零开始：开终端、灌数据、进入程序](#0-从零开始开终端灌数据进入程序必读)
1. [答辩前 checklist](#1-答辩前-checklist)
2. [作业分值与「答错没分」规则](#2-作业分值与答错没分规则)
3. [实现对照总表](#3-实现对照总表实现了--半实现--没做)
4. [**完整答辩脚本（逐步 + 每步 Q&A）**](#4-完整答辩脚本逐步--每步-qa)
5. [救场与常见坑](#5-救场与常见坑)

---

## 0. 从零开始：开终端、灌数据、进入程序（必读）

> **答辩现场第一件事不是讲 Task 1，而是：打开终端 → 进项目目录 → 灌好 35 行数据 → 看到 `CS307-DB>` 提示符。**  
> 下面按「你坐在电脑前、老师还没开始问」的顺序写，逐步复制即可。

### 0.1 你在哪、需要什么

| 项 | 说明 |
|----|------|
| **项目根目录** | `SUSTech-DB-2/engine-project/`（所有命令都在这里执行） |
| **Java** | JDK 17+（与课程框架一致即可） |
| **Maven** | 用于 `mvn compile` / `mvn test` |
| **数据目录** | 运行后生成 `engine-project/CS307-DB/`（表数据 + 元数据，**不要手动乱删正在答辩用的库**） |
| **灌数脚本** | `demo/defense_seed.sql` — 只建表 + 插 35 行 `t` + 3 行 `dept` |
| **交互入口** | `DBEntry.java` — 命令行 REPL，提示符 `CS307-DB>` |
| **批量灌数** | `DemoRunner.java` — `run_defense.sh` / `run_demo.sh` 内部调用 |

**第一次 clone 仓库后**（可选，建议答辩前夜跑一遍）：

```bash
cd "/Users/rickysun/Documents/02 STUDY/DB/SUSTech-DB-2/engine-project"
mvn test -q
```

看到 BUILD SUCCESS / 无 FAILED 即可（约 136 条测试）。

---

### 0.2 三种启动方式（先选对，别混用）

| 方式 | 命令 | 用途 | 答辩现场 |
|------|------|------|----------|
| **A. 灌数 + 进 CLI（推荐）** | `./demo/run_defense.sh --cli` | 清空库 → 灌 defense_seed → 自动启动 DBEntry | **用这个** |
| **B. 只灌数，再手动进 CLI** | `./demo/run_defense.sh` 然后 `mvn -q compile exec:java` | 同上，分两步 | 可以 |
| **C. 一键跑完整演示** | `./demo/run_demo.sh` | 跑 `presentation.sql`（含 UPDATE/索引/事务 COMMIT） | **不要用于交互答辩准备** |

**为什么不能用 `run_demo.sh` 做答辩 baseline？**

- 它会跑完整 `presentation.sql`，包括 `UPDATE id=1`、`COMMIT id=99` 等
- 灌完后 `select count(*) from t` 可能是 **36** 而不是 **35**，和本文 baseline 对不上

---

### 0.3 方式 A（推荐）：一条命令完成「编译 + 灌数 + 进入程序」

**在 Terminal 里逐步执行：**

**第 1 步 — 进入项目目录**

```bash
cd "/Users/rickysun/Documents/02 STUDY/DB/SUSTech-DB-2/engine-project"
```

（Windows 同学把路径改成自己的 clone 路径；务必 `cd` 到 **engine-project**，不是外层 `SUSTech-DB-2`。）

**第 2 步 — 运行答辩灌数脚本（带 `--cli`）**

```bash
./demo/run_defense.sh --cli
```

若提示 `Permission denied`：

```bash
chmod +x demo/run_defense.sh
./demo/run_defense.sh --cli
```

**第 3 步 — 观察 Terminal 输出（灌数阶段）**

正常时应依次看到类似：

```text
Compiling project...
Resetting CS307-DB and loading defense seed...
03:32:16.889 INFO: Successfully created table: t
03:32:16.894 INFO: Successfully created table: dept
03:32:16.974 INFO: |      35       |    ← INSERT t 共 35 行
03:32:16.981 INFO: |       3       |    ← INSERT dept 共 3 行
03:32:17.008 INFO: Defense seed loaded (4 statements).

Defense baseline ready:
  show tables;     -> t, dept
  select count(*) from t where t.age >= 18 and t.gpa >= 3.0;  -> 31
  select max(t.age) from t;  -> 21

Starting interactive CLI...
03:32:xx.xxx INFO: Hello, This is CS307-DB!
03:32:xx.xxx INFO: Initializing...
03:32:xx.xxx INFO: CS307-DB>
```

**讲解话术（可选，10 秒）**：

> 我们先 `./demo/run_defense.sh --cli`：脚本会删掉旧库、执行 `defense_seed.sql` 插入 35 行，满足 PDF「至少 30 行」；然后自动进入我们的 CLI 数据库 `DBEntry`。

**第 4 步 — 光标停在 `CS307-DB>` 后**

- 这里输入 **SQL** 或 **内置命令**（`reset` / `help` / `exit`）
- **每条 SQL 以分号结尾**，输完按 **Enter**
- 结果以 `INFO:` 开头的表格形式打印在下方，然后再次出现 `CS307-DB>`

**此时你已经「进入程序」**，下面 §0.5 做 baseline 核对。

---

### 0.4 方式 B：分两步（灌数与进 CLI 分开）

适合：已经灌过数、只想重启 CLI；或 `--cli` 自动启动失败时。

**步骤 1 — 只灌数（不进入 CLI）**

```bash
cd "/Users/rickysun/Documents/02 STUDY/DB/SUSTech-DB-2/engine-project"
./demo/run_defense.sh
```

看到 `Defense seed loaded (4 statements).` 和 `Start interactive CLI:` 提示即可。

**步骤 2 — 手动启动 DBEntry**

```bash
mvn -q compile exec:java
```

> **注意**：`pom.xml` 里默认 `mainClass` 已是 `DBEntry`，所以这条命令会进交互 CLI。  
> **不要**用 `mvn exec:java -Dexec.mainClass=edu.sustech.cs307.DemoRunner` 当答辩入口——那是批量跑脚本用的。

**等价手动启动（不经过 Maven）**：

```bash
CLASSPATH="target/classes:$(mvn -q dependency:build-classpath -Dmdep.outputFile=/dev/stdout)"
java -cp "$CLASSPATH" edu.sustech.cs307.DBEntry
```

（需先 `mvn -q compile`。）

---

### 0.5 灌数据时底层做了什么（老师问「数据怎么来的」）

`run_defense.sh` 内部等价于：

1. `mvn compile` 编译 Java
2. `java ... DemoRunner demo/defense_seed.sql --quiet`
3. （若 `--cli`）`java ... DBEntry`

`DemoRunner` 对 `defense_seed.sql` 的处理：

1. **`resetDatabase(CS307-DB)`** — 递归删除 `CS307-DB/` 下所有文件，重建空目录（**全新库**）
2. **按顺序执行 4 条语句**（文件里注释行 `--` 会被跳过）：
   - `CREATE TABLE t ...`
   - `CREATE TABLE dept ...`
   - `INSERT INTO t ...`（35 行，一条 bulk insert）
   - `INSERT INTO dept ...`（3 行）
3. 每条 DML 结束后 **`FlushAllPages`**，数据写到磁盘（满足 PDF durability）
4. 关闭 DBManager

**不会执行的内容**（故意不在 seed 里）：UPDATE、DELETE、CREATE INDEX、BEGIN/COMMIT/ROLLBACK。这些留到答辩现场逐步演示。

**磁盘上多了什么：**

```text
engine-project/CS307-DB/
├── meta/meta_data.json    ← 表结构、列 offset/len、索引 catalog
├── t/data                 ← 表 t 的二进制页文件
└── dept/data              ← 表 dept 的二进制页文件
```

---

### 0.6 进入 CLI 后立刻核对 baseline（复制粘贴）

光标在 `CS307-DB>` 后，**逐条**输入（每条回车）：

```sql
show tables;
```

**预期：**

```text
INFO: Tables
INFO: ---------------------------
INFO: t
INFO: dept
INFO: ---------------------------
INFO: CS307-DB>
```

```sql
select count(*) from t;
```

**预期：`35`**（证明 PDF「30+ 行」已满足）

```sql
select count(*) from t where t.age >= 18 and t.gpa >= 3.0;
```

**预期：`31`**（后面 Task 2 COUNT 演示用这个数字）

```sql
select max(t.age) from t;
```

**预期：`21`**

**若任一不对**：不要继续答辩，先输入 `reset`（见 §0.7）或退出后重跑 `./demo/run_defense.sh --cli`。

**核对表（灌数后固定 baseline）**

| SQL | 固定结果 | 用途 |
|-----|----------|------|
| `select count(*) from t;` | **35** | PDF 30+ 行 |
| `select count(*) from t where t.age >= 18 and t.gpa >= 3.0;` | **31** | Task 2 COUNT 演示 |
| `select max(t.age) from t;` | **21** | Task 2 聚合 |
| `select count(*) from t where t.age = 19;` | **9** | PDF 样例 `age=19` |
| `select count(*) from t where t.age > 18;` | **24** | 投影+过滤演示 |

---

### 0.7 CLI 内置命令（不是 SQL）

在 `CS307-DB>` 输入**不带分号**：

| 输入 | 作用 |
|------|------|
| `help` | 打印 help / reset / exit 说明 |
| `reset` | **答辩救场**：清空库 → 重新灌 `defense_seed.sql` → 恢复 35 行 baseline |
| `exit` | 正常退出程序 |

**`reset` 预期输出：**

```text
INFO: Defense seed reloaded: t(35 rows), dept(3 rows). count(*)=31 baseline restored.
INFO: CS307-DB>
```

**何时用 `reset`：**

- 已经演示过 UPDATE / DELETE / 事务，又要回头讲 count=31
- 误删全表、误 `commit` 插入了测试行
- 顺序讲乱了

**`reset` 不会做的**：不会跑 `presentation.sql`，不会自动建索引；索引需现场再 `create index`。

---

### 0.8 方式 C：`run_demo.sh`（彩排冒烟，非答辩 baseline）

```bash
cd engine-project
./demo/run_demo.sh
```

- 清空库 → 顺序执行 `demo/presentation.sql`（约 37 条 SQL）
- **非交互**，跑完自动退出
- 用于：答辩前夜确认「全部功能不报错」
- **不要**在交互答辩开始前用这个库，除非你再 `run_defense.sh --cli` 重置

---

### 0.9 启动失败常见原因

| 现象 | 原因 | 处理 |
|------|------|------|
| `command not found: mvn` | 没装 Maven 或 PATH 不对 | 安装 Maven / IDE 自带 Terminal |
| `Permission denied: run_defense.sh` | 脚本无执行权限 | `chmod +x demo/run_defense.sh` |
| `TABLE_ALREADY_EXIST` | 没清空库就手动 CREATE | 用 `run_defense.sh` 或 CLI 里 `reset` |
| 卡在 `Initializing...` 后退出 | `CS307-DB` 目录损坏 | `rm -rf CS307-DB` 后重跑 `run_defense.sh` |
| count 不是 35/31 | 用了 `run_demo.sh` 或中途改过库 | `reset` 或重灌 |
| Netty `sun.misc.Unsafe` 警告 | 依赖库提示 | **可忽略**，不影响功能 |
| 输 SQL 没反应 | 忘了分号 | SQL 要以 `;` 结尾 |

---

### 0.10 答辩当天时间线（进教室前 5 分钟）

```text
T-5min   打开 Terminal，cd 到 engine-project
T-4min   ./demo/run_defense.sh --cli
T-3min   核对 count(*)=35、条件 count=31
T-2min   队友分工：谁讲 Task1/2/3/4
T-1min   屏幕放大字体，确认投影能看到 CS307-DB>
T-0      开始讲解（从 §10 步骤 1 架构总览）
```

---

## 1. 答辩前 checklist

```bash
cd "/Users/rickysun/Documents/02 STUDY/DB/SUSTech-DB-2/engine-project"
mvn test -q                                    # 可选：确认测试全绿
./demo/run_defense.sh --cli                    # 必做：灌数 + 进入 CS307-DB>
# 在 CS307-DB> 里：select count(*) from t;  → 35
```

**详细进程序步骤见 [§0](#0-从零开始开终端灌数据进入程序必读)。**

**CLI 里搞乱了**：输入 `reset`（不要加引号、不要分号）。

**一键冒烟（不交互，答辩前夜）**：

```bash
./demo/run_demo.sh
```

---

## 2. 作业分值与「答错没分」规则

| 部分 | 分值 | 内容 |
|------|------|------|
| **基础** | 80 | Task 1 (20) + Task 2 基础 (50) + Task 5 (10) |
| **进阶** | 20 | Task 2 进阶 (10) + Task 3 索引 (10) |
| **事务** | 8 | Task 4（溢出只能进进阶，最多 5 分互溢） |

**PDF 原话（极其重要）**：

> Q&A 包括选择题、设计说明、现场改代码。**若回答错误，该部分及相关的基础/进阶要求不得分。**

**PDF 额外「一票否决」**：

| Task | 条件 |
|------|------|
| Task 2 进阶 | 优化器相关 Q&A 答错 → **Task 2 Advance 整段没分** |
| Task 4 | 事务 Q&A 答错 → **Task 4 整段没分** |

**团队策略**：每人死磕 1–2 个 Task；不会的说「这块是 XX 同学负责的」比瞎编强。

---

## 3. 实现对照总表（实现了 / 半实现 / 没做）

### 3.1 一句话总览

我们基于课程 Java 框架，把 **存储层（LRU/Clock/BufferPool）→ 算子执行（Volcano）→ B+ 树索引 → 事务快照** 串成一条可演示的 CLI 数据库；**DELETE、JOIN、聚合、IN/EXISTS、ALTER、IndexScan 优化** 都已实现；**优化器只有「等值 IndexScan」一条规则**，范围谓词、DML 走索引、复杂代价模型未做。

### 3.2 按 PDF 条目对照

| PDF 要求 | 状态 | 大白话怎么实现的 |
|----------|------|------------------|
| **Task 1 LRU** | ✅ | `LRUReplacer` 双向链表 + HashMap，`Victim()` 从 unpinned 链表头淘汰，`Pin/Unpin` 维护引用 |
| **Task 1 Clock** | ✅ | `ClockReplacer` 环形队列 + 引用位，第二次 chance |
| **CREATE TABLE 持久化** | ✅ | 元数据写 `CS307-DB/meta/meta_data.json`，行数据写 `CS307-DB/表名/data` |
| **INT / VARCHAR / DOUBLE 措辞** | ⚠️ 半 | 框架用 `int` / `char(定长64)` / `float(8字节)`，**语义等价**，答辩时说「框架类型名不同」 |
| **INSERT / UPDATE** | ✅ | `InsertOperator` / `UpdateOperator`：SeqScan 找行 → 定长字节写 slot → `FlushAllPages` |
| **DELETE + WHERE** | ✅ | `DeleteOperator`：SeqScan + 内联 WHERE → `DeleteRecord` + `IndexManager.onDelete` |
| **30+ 行数据** | ✅ | `defense_seed.sql` 插入 35 行 |
| **实时写盘 durability** | ✅ | 语句结束 `DBEntry` 调 `FlushAllPages`；BufferPool dirty 页刷回磁盘 |
| **SHOW TABLES / DESCRIBE** | ✅ | DDL Executor 读 MetaManager |
| **DROP TABLE** | ✅ | `DropTableExecutor`；表不存在且无 `IF EXISTS` 则抛异常并打日志 |
| **EXPLAIN** | ✅ | 只打印逻辑计划（含优化后 IndexScan） |
| **Project / Filter / AND OR / 比较** | ✅ | `LogicalPlanner` 建树 → `PhysicalPlanner` 映射 → `ExpressionEvaluator` 求值 |
| **SeqScan 讲解** | ✅ 需口头 | **步骤 4** 下方 Q&A |
| **COUNT + WHERE** | ✅ | `AggregateOperator` 一次性读子算子，HashMap 分组计数 |
| **MAX/MIN/GROUP BY/ORDER BY** | ✅ | `AggregateOperator` + `SortOperator` |
| **Nested Loop Join 等值** | ✅ | `NestedLoopJoinOperator` + ON 条件 Filter |
| **IN / NOT IN / EXISTS** | ✅ | `ExpressionEvaluator` + 子查询计划 |
| **ALTER TABLE 部分** | ✅ 部分 | 仅 **ADD COLUMN / DROP COLUMN** |
| **查询优化器不同计划** | ⚠️ 半 | 只有 `IndexScanOptimizer`：`col = 常量` 且有索引 → IndexScan；其余 SeqScan |
| **B+ 树内存索引** | ✅ | `BPlusTreeIndex`；CREATE/DROP INDEX 改 JSON；`SHOW INDEX` 打印树 |
| **多索引、运行期建索引、insert/delete 维护** | ✅ | `IndexManager.onInsert/onUpdate/onDelete` |
| **TransactionManager 全测试** | ✅ | snapshot 目录拷贝；COMMIT 刷盘删快照；ROLLBACK 恢复快照 |
| **savepoint 四方法** | ✅ | 每个 savepoint 再拍快照，栈管理 |
| **CLI + 异常不崩** | ✅ | `DBEntry` JLine 循环；`DBException` 捕获后继续 |

### 3.3 诚实「没做 / 弱做」清单（主动说，别等老师抓）

| 项 | 说明 |
|----|------|
| 范围谓词 IndexScan 优化 | `col > 5` 仍 **SeqScan + Filter**；B+ 树有 Range API，优化器没接 |
| UPDATE/DELETE 走索引 | DML 一律全表 SeqScan |
| 复合 WHERE 的 IndexScan | 只有「单列等值」一条规则 |
| 完整代价模型优化器 | 无 join reorder、无 cost-based |
| ALTER 其他操作 | 无 RENAME TABLE、MODIFY COLUMN 等 |
| 变长 VARCHAR | 用定长 char 存储 |

---

## 4. 完整答辩脚本（逐步 + 每步 Q&A）

> PDF 明示 Q&A 的考点：**DELETE**（步骤 8）、**SeqScan**（步骤 4）、**COUNT 设计**（步骤 6）、**优化器**（步骤 12 ⚠️ Advance 答错没分）、**事务三问**（步骤 13–14 ⚠️ Task4 答错没分）。  
> 所有 SQL 在 `CS307-DB>` 输入，**以分号结尾**。  
> 下列 **对应源码** 路径均以仓库内 `engine-project/` 为根（答辩时在 IDE 里从该目录打开即可）。

### 4.0.1 步骤 ↔ 源码速查

| 步骤 | Task | 核心文件（点开即讲） |
|------|------|----------------------|
| 0 | 准备 | `demo/run_defense.sh`、`demo/defense_seed.sql`、`src/main/java/edu/sustech/cs307/DemoRunner.java`、`DBEntry.java` |
| 1 | 总览 | `DBEntry.java`、`optimizer/LogicalPlanner.java`、`optimizer/PhysicalPlanner.java`、`optimizer/IndexScanOptimizer.java`、`system/DBManager.java` |
| 2 | Task 1 | `storage/BufferPool.java`、`storage/replacer/LRUReplacer.java`、`storage/replacer/ClockReplacer.java`、`storage/DiskManager.java`、`record/RecordFileHandle.java` |
| 3 | Task 2 DDL | `logicalOperator/ddl/ShowDatabaseExecutor.java`、`DescribeTableExecutor.java`、`CreateTableExecutor.java`、`meta/MetaManager.java` |
| 4 | Task 2 查询 | `physicalOperator/SeqScanOperator.java`、`FilterOperator.java`、`ProjectOperator.java`、`record/BitMap.java`、`optimizer/ExpressionEvaluator.java` |
| 5 | EXPLAIN | `logicalOperator/ddl/ExplainExecutor.java`、`logicalOperator/PlanPrinter.java` |
| 6 | COUNT | `logicalOperator/LogicalAggregateOperator.java`、`physicalOperator/AggregateOperator.java`、`tuple/AggregateTuple.java` |
| 7 | UPDATE | `logicalOperator/LogicalUpdateOperator.java`、`physicalOperator/UpdateOperator.java`、`system/IndexManager.java` |
| 8 | DELETE | `logicalOperator/LogicalDeleteOperator.java`、`physicalOperator/DeleteOperator.java`、`record/RecordFileHandle.java` |
| 9 | 聚合 | `LogicalAggregateOperator.java`、`AggregateOperator.java`、`LogicalSortOperator.java`、`SortOperator.java` |
| 10 | JOIN | `logicalOperator/LogicalJoinOperator.java`、`physicalOperator/NestedLoopJoinOperator.java`、`tuple/JoinTuple.java` |
| 11 | IN/EXISTS/ALTER | `optimizer/ExpressionEvaluator.java`、`tuple/CorrelatedTuple.java`、`logicalOperator/ddl/AlterTableExecutor.java` |
| 12 | Task 3 + 优化 | `optimizer/IndexScanOptimizer.java`、`index/BPlusTreeIndex.java`、`index/bptree/BPlusTree.java`、`physicalOperator/BPlusTreeIndexScanOperator.java`、`logicalOperator/ddl/CreateIndexExecutor.java`、`system/IndexManager.java` |
| 13 | Task 4 事务 | `system/TransactionManager.java`、`system/DBManager.java`、`storage/BufferPool.java` |
| 14 | SAVEPOINT | `system/TransactionManager.java`（savepoint 栈 + `restoreFromSnapshot`） |
| 15 | Task 5 CLI | `DBEntry.java`、`exception/DBException.java` |

完整路径前缀：`engine-project/src/main/java/edu/sustech/cs307/`（上表未写全包名的 Java 文件均在此目录下）。


| 时间 | 步骤 | Task | 是否改库 |
|------|------|------|----------|
| 课前 | **0. 灌数 + 进 CLI** | 准备 | 重置库 |
| 0:00–0:30 | 1. 架构开场 | 总览 | 否 |
| 0:30–1:00 | 2. Task 1 口头 | Task 1 | 否 |
| 1:00–3:30 | 3–8. Task 2 基础 | Task 2 | 步骤 7–8 改库 |
| 3:30–5:30 | 9–11. Task 2 进阶 | Task 2 Adv | 否* |
| 5:30–6:30 | 12. Task 3 索引 | Task 3 | 建索引 |
| 6:30–7:30 | 13–14. Task 4 事务 | Task 4 | 是 |
| 7:30–8:00 | 15. Task 5 收尾 | Task 5 | 否 |

\*步骤 11 ALTER 会改表结构，但不影响已演示完的 count=31。

---

### 步骤 0：灌数据 + 进入程序（课前 / 答辩开始前必做）

**对应源码 / 文件**：

| 用途 | 路径 |
|------|------|
| 答辩启动脚本 | `engine-project/demo/run_defense.sh` |
| 35 行 baseline SQL | `engine-project/demo/defense_seed.sql` |
| 灌数 / 重置库 | `engine-project/src/main/java/edu/sustech/cs307/DemoRunner.java` |
| CLI 入口、`reset` 命令 | `engine-project/src/main/java/edu/sustech/cs307/DBEntry.java` |
| 运行时数据目录 | `engine-project/CS307-DB/`（`meta/meta_data.json`、各表 `data` 文件） |
| baseline 行数测试 | `engine-project/src/test/java/system/DefenseSeedTest.java` |

**Terminal（不在 CS307-DB> 里，是系统 Shell）：**

```bash
cd "/Users/rickysun/Documents/02 STUDY/DB/SUSTech-DB-2/engine-project"
./demo/run_defense.sh --cli
```

**等到出现：**

```text
INFO: CS307-DB>
```

**立刻在 CLI 里核对（复制粘贴）：**

```sql
select count(*) from t;
select count(*) from t where t.age >= 18 and t.gpa >= 3.0;
```

**必须看到 `35` 和 `31`。**

**话术（20 秒）**：

> 各位老师好。我们用的是课程 Java 框架实现的 CS307 数据库引擎。  
> 答辩数据通过 `defense_seed.sql` 预先灌入表 t **35 行**，满足 Project2 PDF 至少 30 行的要求。  
> 下面按 PDF 的 Task 1 到 Task 5 顺序演示。

**改库后救场**：`CS307-DB>` 输入 `reset` 回 baseline。

**可能提问 & 直接答案**

**问：答辩数据是怎么灌进数据库的？**

**答：** 我们执行 `./demo/run_defense.sh --cli`，脚本内部先 `mvn compile`，再启动 `DemoRunner` 加载 `demo/defense_seed.sql`。`DemoRunner.bootstrapDefenseDatabase` 会先调用 `resetDatabase`，把整个 `CS307-DB/` 目录清空重建，然后按顺序执行 seed 里的四条语句：两次 `CREATE TABLE`、一次给表 `t` 插入 35 行的 bulk `INSERT`、一次给 `dept` 插入 3 行。每条会走完整执行路径（LogicalPlanner → PhysicalPlanner → 算子执行），并在语句结束后 `FlushAllPages`，所以数据是持久化到磁盘的，不是只在内存里。

**问：为什么必须是 35 行？**

**答：** Project2 PDF 要求答辩时至少一张表有 30 行以上数据，用来测试存储和扫描稳定性。我们的 `defense_seed.sql` 固定插入 35 行到表 `t`，答辩前用 `select count(*) from t` 应得到 35；用带条件的 count（age>=18 and gpa>=3.0）应得到 31，这是后面 COUNT 演示的基准数字。

**问：演示中途搞乱了怎么办？**

**答：** 在 `CS307-DB>` 里输入 `reset`（不要加分号）。`DBEntry` 会先 Flush 并关闭当前连接，再重新跑 `bootstrapDefenseDatabase`，恢复到和步骤 0 完全相同的 baseline：t 有 35 行、dept 有 3 行，没有 UPDATE/DELETE/索引/事务的副作用。如果 reset 也失败，就退出 CLI，重新跑 `./demo/run_defense.sh --cli`。



---

### 步骤 1：架构总览（30 秒，不敲 SQL）

**对应源码 / 文件**：

| 模块 | 路径 |
|------|------|
| SQL 解析 + REPL 主循环 | `engine-project/src/main/java/edu/sustech/cs307/DBEntry.java` |
| 逻辑计划 | `engine-project/src/main/java/edu/sustech/cs307/optimizer/LogicalPlanner.java` |
| 逻辑优化（IndexScan） | `engine-project/src/main/java/edu/sustech/cs307/optimizer/IndexScanOptimizer.java` |
| 物理计划 | `engine-project/src/main/java/edu/sustech/cs307/optimizer/PhysicalPlanner.java` |
| 库总控 | `engine-project/src/main/java/edu/sustech/cs307/system/DBManager.java` |
| 页缓存 | `engine-project/src/main/java/edu/sustech/cs307/storage/BufferPool.java` |
| 磁盘 I/O | `engine-project/src/main/java/edu/sustech/cs307/storage/DiskManager.java` |
| 架构说明（长文） | `DEFENSE.md` §1–§2 |

**操作**：对着投影 / 文档架构图讲，Terminal 保持 `CS307-DB>` 即可。

**话术**：

> 用户 SQL 进入 `DBEntry` → `LogicalPlanner` 建逻辑计划 → `IndexScanOptimizer` 可选优化 → `PhysicalPlanner` 生成物理算子 → Volcano 迭代执行 → 底层 `BufferPool` / 磁盘 `CS307-DB`。  
> Task 1 页缓存；Task 2 查询算子；Task 3 B+ 树；Task 4 事务快照；Task 5 就是这个 CLI。

**可能提问 & 直接答案**

**问：一条 SQL 从输入到输出，完整经过哪些模块？**

**答：** 用户在 `DBEntry` 的 REPL 里输入 SQL 字符串。程序先用 JSQLParser 把文本解析成 AST（Select/Insert/Update 等 Statement 对象）。若是 DML/DQL，则进入 `LogicalPlanner`：根据语句类型构建逻辑算子树（TableScan、Filter、Project、Aggregate 等）；对 SELECT 还会在 Filter 之后调用 `IndexScanOptimizer` 尝试把「等值条件 + 有索引」的子树替换成 IndexScan。接着 `PhysicalPlanner` 递归地把每个逻辑节点映射成具体 Java 物理算子（如 `SeqScanOperator`、`FilterOperator`）。执行引擎调用根算子的 `Begin()`，然后循环 `hasNext()` / `Next()` / `Current()` 把结果行格式化成表格打印。最后 `DBEntry` 对该条语句调用 `BufferPool.FlushAllPages`，把 dirty 页写回 `CS307-DB/`。DDL 和事务命令则在 LogicalPlanner 里直接执行 Executor 或 TransactionManager，不生成物理算子树。

**问：逻辑计划和物理计划有什么区别？**

**答：** 逻辑计划描述的是「要做什么」，与具体算法无关，所以 `EXPLAIN` 打印的是逻辑树，例如 `TableScanOperator(table=t)`、`LogicalFilterOperator`。物理计划描述的是「怎么做」，是 LogicalPlanner 输出经 PhysicalPlanner 映射后的可执行 Java 类，例如逻辑上的 TableScan 对应物理上的 `SeqScanOperator`，Filter 对应 `FilterOperator`。优化器（IndexScanOptimizer）改的是逻辑层；PhysicalPlanner 基本是一对一翻译，不再做规则优化。



---

### 步骤 2：Task 1 存储（30 秒，无 SQL，可选跑测试）

**对应源码 / 文件**：

| 组件 | 路径 |
|------|------|
| BufferPool（pin/unpin/换页） | `engine-project/src/main/java/edu/sustech/cs307/storage/BufferPool.java` |
| LRU 替换 | `engine-project/src/main/java/edu/sustech/cs307/storage/replacer/LRUReplacer.java` |
| Clock 替换（运行时默认） | `engine-project/src/main/java/edu/sustech/cs307/storage/replacer/ClockReplacer.java` |
| 4KB 页 | `engine-project/src/main/java/edu/sustech/cs307/storage/Page.java` |
| 磁盘读写 | `engine-project/src/main/java/edu/sustech/cs307/storage/DiskManager.java` |
| 堆表文件 / FetchPage | `engine-project/src/main/java/edu/sustech/cs307/record/RecordFileHandle.java` |
| slot 占用位图 | `engine-project/src/main/java/edu/sustech/cs307/record/BitMap.java` |
| 单页 record 布局 | `engine-project/src/main/java/edu/sustech/cs307/record/RecordPageHandle.java` |
| 测试 | `engine-project/src/test/java/storage/LRUReplacerTest.java`、`ClockReplacerTest.java`、`BufferPoolTest.java` |

**操作（可选，另开 Terminal 标签页）**：

```bash
cd engine-project
mvn test -Dtest=LRUReplacerTest,ClockReplacerTest -q
```

**话术（可选）**：BufferPool + LRU/Clock；SeqScan 读页走 `FetchPage` / pin / unpin。

**可能提问 & 直接答案**（PDF Task 1）

**问：LRU 页替换算法里 Victim() 怎么选页？**

**答：** 我们在 `LRUReplacer` 里用双向链表 `LRUList` 维护所有 **unpinned** 的 frame。页被 pin 时从链表移除并加入 `pinnedFrames`，不可淘汰；unpin 时加入链表 **尾部**（表示最近才释放，是最新使用的 unpinned 页）。`Victim()` 从链表 **头部** `removeFirst()` 取 frame，即 **最久没有被访问的 unpinned 页**。若链表为空（全部 pinned 或 replacer 无候选），返回 -1，BufferPool 无法换页。这通过了课程框架的 `LRUReplacerTest`。

**问：Pin 和 Unpin 分别做什么？dirty 页淘汰前怎么处理？**

**答：** `Pin(frameId)` 表示该 frame 正被算子使用（FetchPage 时 pin_count 从 0 变 1），必须从 unpinned 集合和 LRU 链表中摘掉，放进 `pinnedFrames`，这样 replacer 不会把它选为 Victim。`Unpin(frameId)` 是引用结束，frame 回到 unpinned 并 `addLast` 到 LRU 链表尾部。LRU 本身不处理 dirty；是 `BufferPool` 在 `find_victim_page` 里先调 `Victim()` 得到牺牲 frame，若该页 `isDirty==true`，先 `FlushPage` 写回磁盘，再把新页读入这个 frame。

**问：Clock 和 LRU 有什么区别？你们运行时用的是哪个？**

**答：** LRU 用链表严格维护时间顺序。Clock 用固定大小环形数组 + 时钟指针 + ref bit：扫描 unpinned 槽位，若 ref=1 则清零并给「第二次机会」，若 ref=0 则选为 Victim，是 LRU 的近似实现，开销更小。Task 1 作业要求我们 **都实现** 并通过测试；实际 `DemoRunner.createDbManager` 构造 BufferPool 时默认注入的是 **ClockReplacer**，但 Task 1 答辩应能讲清 LRU 原理，因为 SeqScan 读页依赖的正是这套 pin/unpin + replacer 机制。

**问：SeqScan 和 BufferPool 是什么关系？**

**答：** SeqScan **不拥有** BufferPool，BufferPool 是 DBManager 下全库共享的存储层组件。`SeqScanOperator` 通过 `RecordFileHandle.FetchPageHandle(pageNum)` 间接调用 `BufferPool.FetchPage` 把磁盘 4KB 页读进内存 frame；读完当前页后 `UnpinPageHandle(..., dirty=false)` 因为只读扫描不会改页内容。所以 Task 1 和 Task 2 是连在一起的：没有 BufferPool，SeqScan 每次都要直接磁盘 I/O。

**问：（选择题）正在被 pin 的页会被 LRU 淘汰吗？**

**答：** 不会。只有 unpinned 的 frame 才会进入 replacer 的候选集合；pin 中的页在 `pinnedFrames` 里，根本不在 LRU 链表中，`Victim()` 看不到它们。



---

### 步骤 3：Task 2 DDL — SHOW / DESCRIBE

**对应源码 / 文件**：

| 功能 | 路径 |
|------|------|
| SHOW TABLES | `engine-project/src/main/java/edu/sustech/cs307/logicalOperator/ddl/ShowDatabaseExecutor.java` |
| DESCRIBE | `engine-project/src/main/java/edu/sustech/cs307/logicalOperator/ddl/DescribeTableExecutor.java` |
| CREATE TABLE | `engine-project/src/main/java/edu/sustech/cs307/logicalOperator/ddl/CreateTableExecutor.java` |
| DROP TABLE | `engine-project/src/main/java/edu/sustech/cs307/logicalOperator/ddl/DropTableExecutor.java` |
| 元数据 catalog | `engine-project/src/main/java/edu/sustech/cs307/meta/MetaManager.java` |
| 表/列定义 | `engine-project/src/main/java/edu/sustech/cs307/meta/TableMeta.java`、`ColumnMeta.java` |
| 持久化 JSON | `engine-project/CS307-DB/meta/meta_data.json` |
| 类型系统 | `engine-project/src/main/java/edu/sustech/cs307/value/ValueType.java` |

**输入：**

```sql
show tables;
```

**预期：**

```text
INFO: Tables
INFO: t
INFO: dept
```

**输入：**

```sql
describe t;
```

**预期四列：id int, name char, age int, gpa float**

**话术**：元数据在 `meta_data.json`，重启后仍在；类型名框架用 char/float，对应 PDF 的字符串和浮点。

**可能提问 & 直接答案**（PDF §1.1 DDL）

**问：SHOW TABLES 的数据从哪来？**

**答：** 不是去扫 `CS307-DB/` 目录下的文件夹名，而是 `ShowDatabaseExecutor` 通过 `MetaManager` 读取 `CS307-DB/meta/meta_data.json` 里 catalog 登记的表名列表并打印。CREATE TABLE 时会把表结构写入这个 JSON，同时创建 `CS307-DB/表名/data` 二进制文件；SHOW 只展示元数据里「已知有哪些表」。

**问：DESCRIBE 一张不存在的表会怎样？**

**答：** `DescribeTableExecutor` 查 MetaManager 时若表不存在，会抛出 `DBException`（例如 TABLE_DOES_NOT_EXIST）。`DBEntry` 的主循环 catch 住这个异常，打印 ERROR 日志和堆栈，但 **不会退出程序**，继续显示 `CS307-DB>` 等待下一条 SQL。这符合 PDF「成功或失败都不影响程序继续运行」的要求。

**问：DROP TABLE 怎么处理表不存在的情况？**

**答：** `DropTableExecutor` 调用 `DBManager.dropTable`。若 SQL 写了 `DROP TABLE IF EXISTS`，表不存在时打 INFO 日志并跳过；若没有 IF EXISTS，则抛异常并记录错误，同样由 DBEntry 捕获，CLI 继续运行。成功 drop 时会从 meta JSON 删除表定义，并清理该表 data 文件及关联索引。

**问：框架用 int/char/float，PDF 写 INT/VARCHAR/DOUBLE，怎么解释？**

**答：** 这是课程框架的类型命名，和 PDF 措辞不同但语义对应：`int` 是 8 字节整型；`char` 是 **定长 64 字节** 字符串（类似 VARCHAR 但定长存储，不足补零）；`float` 是 8 字节浮点（对应 DOUBLE 精度）。CREATE TABLE 时在 MetaManager 里计算每列 offset 和 len，写入 meta JSON，SeqScan 读 record 时按 offset 切片解析。



---

### 步骤 4：Task 2 查询 — 投影 + 过滤

**对应源码 / 文件**：

| 层次 | 路径 |
|------|------|
| 建 SELECT 逻辑树 | `engine-project/src/main/java/edu/sustech/cs307/optimizer/LogicalPlanner.java`（`handleSelect`） |
| 逻辑算子 | `engine-project/src/main/java/edu/sustech/cs307/logicalOperator/LogicalTableScanOperator.java`、`LogicalFilterOperator.java`、`LogicalProjectOperator.java` |
| 物理算子 | `engine-project/src/main/java/edu/sustech/cs307/physicalOperator/SeqScanOperator.java`、`FilterOperator.java`、`ProjectOperator.java` |
| WHERE 求值 | `engine-project/src/main/java/edu/sustech/cs307/optimizer/ExpressionEvaluator.java` |
| 物理计划映射 | `engine-project/src/main/java/edu/sustech/cs307/optimizer/PhysicalPlanner.java` |
| 读 record / tuple | `engine-project/src/main/java/edu/sustech/cs307/record/RecordFileHandle.java`、`tuple/TableTuple.java`、`tuple/ProjectTuple.java` |
| 扫描跳过已删 slot | `engine-project/src/main/java/edu/sustech/cs307/record/BitMap.java` |

**输入：**

```sql
select t.id, t.name from t where t.age > 18;
```

**预期**：多行（35 行数据下 **24 行**）；至少能看到 id=2(b)、4(abc) 等 age≥19 的行。

**PDF 样例（可选多敲一条）：**

```sql
select * from t where t.age = 19;
```

**预期：9 行**（id=2,4,8,12,16,20,24,28,32）

**话术**：Volcano 流水线 — Project 要列、Filter 要条件、SeqScan 才读下一行；读页走 BufferPool（Task 1）。

**可能提问 & 直接答案**（PDF §1.2 算子 + §1.3 **SeqScan 明示 Q&A**）

**问：这条 SELECT 的逻辑计划和物理计划分别是什么？**

**答：** 对 `select t.id, t.name from t where t.age > 18`，`LogicalPlanner.handleSelect` 依次构建：叶节点 `LogicalTableScanOperator(t)` → 因有 WHERE 包一层 `LogicalFilterOperator(age>18)` → 无聚合函数则包 `LogicalProjectOperator(id,name)`。物理层由 `PhysicalPlanner` 映射为：`SeqScanOperator` → `FilterOperator` → `ProjectOperator`。EXPLAIN 打印的是逻辑树前三层（Project/Filter/TableScan），执行时用的是右侧这组物理类。

**问：Volcano 模型下，Filter 和 SeqScan 是怎么配合的？**

**答：** 我们用的是 **pull 模型**（迭代器模型）：`DBEntry` 驱动最外层 Project 的 `hasNext()`，Project 向 Filter 要行，Filter 在内部循环调用 SeqScan 的 `Next()`/`Current()`，直到得到一行满足 `age>18` 才向上返回。SeqScan **不会**先把 35 行全部读进内存再过滤；而是「外层要一行，里层才读下一 slot」。所以不存在「谁先全部执行完」的问题，两者是流水线式协作。

**问：SeqScanOperator 的职责是什么？Begin() 做什么？**

**答：** SeqScan 是算子树的 **叶子数据源**，没有子算子。它只负责从堆表文件递出 **完整行** `TableTuple`（所有列都在），**不做** WHERE 过滤，**不做** 列投影。`Begin()` 里调用 `RecordManager.OpenFile(tableName)` 打开 `CS307-DB/t/data`，读 FileHeader 得到 `totalPages` 和 `recordsPerPage`，把扫描起点设为 `currentPageNum=1`（page 0 是文件头页）、`currentSlotNum=0`，并标记 `isOpen=true`。

**问：hasNext() 和 Next() 有什么区别？（PDF 要求详细讲 SeqScan，常考）**

**答：** `hasNext()` 从当前 `(currentPageNum, currentSlotNum)` 开始双重循环：遍历每一页、每一个 slot，用 `BitMap.isSet(bitmap, slotNum)` 判断该 slot 是否存有有效记录。找到第一个有效 slot 就返回 true，**但此时还不读 record 字节，也不移动「已读出」的游标**，只是探测「还有没有下一行」。`Next()` 在被调用时先通过 `hasNext()` 确认有行，然后构造 `RID(pageNum, slotNum)` 调 `GetRecord(rid)` 把定长字节读入 `currentRecord`，接着 **把 currentSlotNum++**（必要时翻页），最后对该页 `UnpinPageHandle(..., dirty=false)`。所以：**hasNext 负责找位置，Next 负责真正读数据和推进游标**。

**问：Current() 里的 RID 为什么用 slotNum-1？Record 和 TableTuple 什么关系？**

**答：** 因为 `Next()` 读完一行后已经把 `currentSlotNum` 加 1 指向下一个待检查 slot，而 `Current()` 要表示 **刚读出来那一行** 的 RID，所以用 `slotNum-1`。磁盘上每行是一个定长 byte 数组（Record），表 t 一行约 88 字节；`TableMeta` 里每列有 offset/len（存在 meta JSON）。`TableTuple` = Record + schema，上层调 `getValue("age")` 时按 offset 从字节切片转成 `Value` 对象。

**问：BitMap 是干什么的？**

**答：** 每个数据页有一个 bitmap，标记每个 slot 当前是否存有 **有效记录**。INSERT 分配 slot 时置位；DELETE 时 `BitMap.reset` 清位。SeqScan 只遍历 isSet 为 true 的 slot，所以 DELETE 后即使 slot 里旧字节还在，也不会再被扫到。这是堆表常见的 slot 管理方式。

**问：Filter 和 SeqScan「谁先执行完」？**

**答：** 这个问题本身不适用于 Volcano 模型。Filter 不会等 SeqScan 扫完整个表；SeqScan 也不会等 Filter 处理完所有行。实际是 Filter 需要一行时才驱动 SeqScan 读下一行，可能 Scan 连续跳过多个不满足条件的 slot，Filter 才向上输出一行。这是 **按需拉取**，不是批处理。



---

### 步骤 5：EXPLAIN 逻辑计划

**对应源码 / 文件**：

| 功能 | 路径 |
|------|------|
| EXPLAIN 入口 | `engine-project/src/main/java/edu/sustech/cs307/logicalOperator/ddl/ExplainExecutor.java` |
| 打印逻辑树 | `engine-project/src/main/java/edu/sustech/cs307/logicalOperator/PlanPrinter.java` |
| 建逻辑计划（同 SELECT） | `engine-project/src/main/java/edu/sustech/cs307/optimizer/LogicalPlanner.java` |
| 优化后再打印 | `engine-project/src/main/java/edu/sustech/cs307/optimizer/IndexScanOptimizer.java` |

**输入：**

```sql
explain select t.id, t.name from t where t.age > 18;
```

**预期恰好 3 行：**

```text
INFO: ProjectOperator(selectItems=[t.id, t.name])
INFO: LogicalFilterOperator(condition = t.age > 18)
INFO: TableScanOperator(table = t)
```

**话术**：EXPLAIN 只打印逻辑计划、不返回数据；没写 WHERE 就没有 Filter 节点。

**可能提问 & 直接答案**

**问：EXPLAIN 会真正执行查询、返回数据行吗？**

**答：** 不会。`ExplainExecutor` 取出 EXPLAIN 内层的 SELECT 语句，调用 `LogicalPlanner.handleSelect` 构建逻辑计划（同样会走 IndexScanOptimizer），然后用 `PlanPrinter` 自顶向下把逻辑算子树打印成字符串。不会调用 PhysicalPlanner 去执行，也不会读表数据。所以 EXPLAIN 看到的是 **优化后的逻辑计划**，不是运行时算子逐行输出的结果。

**问：EXPLAIN 里的 TableScanOperator 和执行时的 SeqScanOperator 是什么关系？**

**答：** EXPLAIN 输出的是 **逻辑算子** 的名字，例如 `TableScanOperator(table = t)`，对应类 `LogicalTableScanOperator`。真正执行时，`PhysicalPlanner.handleTableScan` 会实例化 **物理算子** `SeqScanOperator`，它实现 Volcano 接口，从磁盘逐 slot 读 record。二者一一对应：逻辑 TableScan = 物理 SeqScan，Filter = FilterOperator，Project = ProjectOperator。

**问：如果 SELECT 没有写 WHERE，计划里会有 Filter 吗？**

**答：** 不会。`LogicalPlanner.handleSelect` 里只有 `plainSelect.getWhere() != null` 时才创建 `LogicalFilterOperator` 节点。没有 WHERE 的计划通常是 `Project → TableScan` 两层（或 Aggregate 等），答辩时可以强调：「只有 SQL 写了 WHERE，EXPLAIN 才会出现 Filter」——这也是 PDF 示例和作业常考的坑。



---

### 步骤 6：COUNT（PDF 明示 Q&A）

**对应源码 / 文件**：

| 层次 | 路径 |
|------|------|
| 逻辑聚合 | `engine-project/src/main/java/edu/sustech/cs307/logicalOperator/LogicalAggregateOperator.java` |
| 物理聚合（blocking） | `engine-project/src/main/java/edu/sustech/cs307/physicalOperator/AggregateOperator.java` |
| 过滤子树 | `engine-project/src/main/java/edu/sustech/cs307/physicalOperator/FilterOperator.java`、`SeqScanOperator.java`（见步骤 4） |
| 聚合结果 tuple | `engine-project/src/main/java/edu/sustech/cs307/tuple/AggregateTuple.java` |
| 计划构建 | `engine-project/src/main/java/edu/sustech/cs307/optimizer/LogicalPlanner.java`（`handleSelect` 聚合分支） |
| 测试 | `engine-project/src/test/java/system/AggregateOrderByTest.java` |

**输入：**

```sql
select count(*) from t where t.age >= 18 and t.gpa >= 3.0;
```

**预期：`31`**

**话术**：Filter 先筛 → AggregateOperator 阻塞读尽子算子计数；35 行里 gpa<3.0 且 age≥18 有 4 行（id 4/15/25/26），35−4=31。

**可能提问 & 直接答案**（PDF §1.3 **Explain COUNT design** 明示 Q&A）

**问：请解释 COUNT 的逻辑计划是怎么建的（Explain your design）。**

**答：** 以 `select count(*) from t where t.age >= 18 and t.gpa >= 3.0` 为例，`LogicalPlanner.handleSelect` 先建 `LogicalTableScanOperator(t)`，因为有 WHERE 所以包 `LogicalFilterOperator(age>=18 AND gpa>=3.0)`。SELECT 列表里有聚合函数 `count(*)`，所以不再建 Project，而是建 `LogicalAggregateOperator` 作为根（若还有 ORDER BY 则 Aggregate 外面再包 Sort）。逻辑树形状是：

```
LogicalAggregateOperator(COUNT(*))
  └── LogicalFilterOperator(...)
        └── LogicalTableScanOperator(t)
```

WHERE 在 Aggregate **下面**，保证先过滤再计数。这条 SQL 的条件是范围比较，IndexScanOptimizer 不会把它改成 IndexScan，所以 Filter 下仍是 TableScan。

**问：物理层怎么执行？COUNT 在哪个类里算？**

**答：** PhysicalPlanner 递归生成 `AggregateOperator` → `FilterOperator` → `SeqScanOperator`。`AggregateOperator` 是 **blocking 算子**：第一次上层调 `hasNext()` 时，会进入 `evaluateAggregations()`，用 while 循环把子算子 **所有行读尽**（child.hasNext/Next/Current），对每一行在 `GroupAccumulator` 里做 count++。没有 GROUP BY 时，所有行归入同一个 groupKey=""，最终 `resultTuples` 里只有 **一行** 计数结果，再通过 Volcano 接口输出。所以 COUNT 必须等 Filter 下方所有匹配行都上来才能给出总数。

**问：WHERE 条件是在 Aggregate 里算的吗？**

**答：** 不是。WHERE 完全由下层 `FilterOperator` 完成：Filter 向 SeqScan 拉行，用 `ExpressionEvaluator` 评估 `age>=18 AND gpa>=3.0`，只有放行的行才会作为 Filter 的输出被 Aggregate 看到。Aggregate **不负责谓词**，只负责聚合。这样设计和 `SELECT col, count(*) ... GROUP BY col` 一致：Filter 子树可复用。

**问：演示结果 31 怎么来的？**

**答：** baseline 共 35 行。条件要求 age>=18（35 行都满足）且 gpa>=3.0。不满足 gpa>=3.0 且 age>=18 的有 4 行：id 为 **4、15、25、26**（gpa 分别 2.34、2.9、2.8、2.9）。所以 35−4=**31**。答辩若被追问，可以补一句：「也可以现场 `select id from t where age>=18 and gpa<3` 验证这 4 个 id」。



---

### 步骤 7：UPDATE

**对应源码 / 文件**：

| 层次 | 路径 |
|------|------|
| 逻辑 UPDATE | `engine-project/src/main/java/edu/sustech/cs307/logicalOperator/LogicalUpdateOperator.java` |
| 物理 UPDATE | `engine-project/src/main/java/edu/sustech/cs307/physicalOperator/UpdateOperator.java` |
| 全表扫描找行 | `engine-project/src/main/java/edu/sustech/cs307/physicalOperator/SeqScanOperator.java` |
| 写回 slot | `engine-project/src/main/java/edu/sustech/cs307/record/RecordFileHandle.java`（`UpdateRecord`） |
| 索引维护 | `engine-project/src/main/java/edu/sustech/cs307/system/IndexManager.java`（`onUpdate`） |
| 计划入口 | `engine-project/src/main/java/edu/sustech/cs307/optimizer/LogicalPlanner.java`（`handleUpdate`） |

**输入：**

```sql
update t set t.name = 'apple' where t.id = 1;
select t.id, t.name from t where t.id = 1;
```

**预期：**

```text
INFO: |update.numberOfUpdatedRows| → 1
INFO: | 1 | apple |
```

**话术**：UpdateOperator 在 Begin() 里 SeqScan + 写回 slot + 维护索引。

**注意**：此步之后 id=1 的 name 已不是 `'a'`；若要 baseline 用 `reset`。

**可能提问 & 直接答案**

**问：UPDATE 语句的完整执行路径是什么？**

**答：** JSQLParser 解析为 `Update` Statement → `LogicalPlanner.handleUpdate` 生成 `LogicalUpdateOperator`（保存 SET 子句和 WHERE），子节点是 `LogicalTableScanOperator`。`PhysicalPlanner.handleUpdate` 生成 `UpdateOperator`，其唯一子算子必须是 `SeqScanOperator`（构造时 instanceof 检查）。与 SELECT 不同，UPDATE 的 **全部写操作在 `UpdateOperator.Begin()` 里完成**：循环 SeqScan 每一行，用 `ExpressionEvaluator` 判 WHERE，匹配则计算新列值、序列化成定长字节、`UpdateRecord` 写回同一 RID，并调 `IndexManager.onUpdate` 维护 B+ 树。`Begin()` 结束后，对外只通过 Volcano 接口输出 **一行** `update.numberOfUpdatedRows`。最后 `DBEntry` 对该语句 `FlushAllPages` 持久化。

**问：UPDATE 和 DELETE 在存储层有什么区别？**

**答：** UPDATE 是 **原地更新**：RID（pageNum, slotNum）不变，`RecordFileHandle.UpdateRecord` 把新字节写进同一 slot，BitMap 仍标记该 slot 有效。DELETE 是 **释放 slot**：`DeleteRecord` 对 BitMap 做 reset，页内有效记录数减 1，该 slot 在 SeqScan 时会被跳过；若页变非满还可能挂到空闲页链表。索引方面：UPDATE 若改了索引列，会 delete 旧键再 insert 新键；DELETE 则 `onDelete` 从 B+ 树移除键。



---

### 步骤 8：DELETE（PDF 明示 Q&A）

**对应源码 / 文件**：

| 层次 | 路径 |
|------|------|
| 逻辑 DELETE | `engine-project/src/main/java/edu/sustech/cs307/logicalOperator/LogicalDeleteOperator.java` |
| 物理 DELETE | `engine-project/src/main/java/edu/sustech/cs307/physicalOperator/DeleteOperator.java` |
| 释放 slot / BitMap | `engine-project/src/main/java/edu/sustech/cs307/record/RecordFileHandle.java`（`DeleteRecord`） |
| 页内有效计数 | `engine-project/src/main/java/edu/sustech/cs307/record/RecordPageHandle.java` |
| 索引维护 | `engine-project/src/main/java/edu/sustech/cs307/system/IndexManager.java`（`onDelete`） |
| WHERE 求值 | `engine-project/src/main/java/edu/sustech/cs307/optimizer/ExpressionEvaluator.java` |
| 计划入口 | `engine-project/src/main/java/edu/sustech/cs307/optimizer/LogicalPlanner.java`（`handleDelete`） |

**输入：**

```sql
delete from t where t.id = 35;
select count(*) from t;
```

**预期：**

```text
INFO: |delete.numberOfDeletedRows| → 1
INFO: count(*) → 34
```

**可能提问 & 直接答案**（PDF §1.2 **DELETE 明示 Q&A**）

**问：DELETE 从 SQL 解析到落盘的完整链路？**

**答：** 用户 SQL 进入 `DBEntry` → `LogicalPlanner.resolveAndPlan` → JSQLParser 得到 `Delete` → `handleDelete` 建逻辑树：`LogicalDeleteOperator` 包一层 `LogicalTableScanOperator`（注意：**没有** 单独的 LogicalFilter 节点，WHERE 表达式挂在 Delete 节点上）。`PhysicalPlanner` 生成 `DeleteOperator(SeqScanOperator, tableName, whereExpr, dbManager)`。执行时 `DeleteOperator.Begin()` 打开 SeqScan，循环每一行，在循环内用 `ExpressionEvaluator` 评估 WHERE，匹配则 `DeleteRecord` + `IndexManager.onDelete`，并 `deleteCount++`。`Begin()` 返回后，DBEntry 对 DeleteOperator 调一次 `Next()`/`Current()` 得到虚拟行 `delete.numberOfDeletedRows`。语句结束 `FlushAllPages` 把 bitmap 和页头的修改写盘。

**问：为什么 DELETE 不用 FilterOperator，而是在 DeleteOperator 里内联 WHERE？**

**答：** SELECT 的 Filter 是 **读路径**：Filter 向子算子要行，匹配才向上 `Current()` 输出，供 Project 等消费。DELETE 是 **写路径**：需要在判断匹配的 **同一时刻** 对磁盘做 `DeleteRecord`，并不想把「被删的行」作为查询结果向上传递。所以我们在 `DeleteOperator.Begin()` 里直接调 `ExpressionEvaluator`，与 `UpdateOperator` 完全同构。逻辑计划里也没有 Filter 节点，WHERE 存在 `LogicalDeleteOperator` 的字段里，由物理 Delete 算子消费。

**问：DeleteRecord 在存储层具体做什么？DELETE 会用 IndexScan 加速吗？**

**答：** `RecordFileHandle.DeleteRecord(RID)` 先 `FetchPageHandle` 取页（经 BufferPool），对该 slot 调 `BitMap.reset` 标记空闲，页头 `numberOfRecords--`，若页不再满且尚未在空闲链上可能 `deletePageHandle` 挂到 free list，最后 `unpin_page(..., dirty=true)` 等待 Flush。**物理字节不一定擦除**，但 SeqScan 不会再返回该行。DELETE **不会** 走 IndexScan：物理计划固定 SeqScan 全表；若表上有索引，只是在删行后用 `onDelete` **维护** B+ 树键，不是用索引定位要删的行。

**问：没有 WHERE 的 DELETE 会怎样？WHERE 在哪个类求值？**

**答：** 若 `whereExpr == null`，循环里条件恒 true，会对 **每一个有效 slot** 调 `DeleteRecord`，等于删全表。答辩演示务必带 WHERE。WHERE 表达式统一由 `edu.sustech.cs307.optimizer.ExpressionEvaluator.evaluate(tuple, whereExpr, dbManager)` 求值，Filter、UPDATE、DELETE 都用这一类，支持 AND/OR/比较/IN/EXISTS 等。



---

### 步骤 9：Task 2 进阶 — 聚合

**对应源码 / 文件**：

| 功能 | 路径 |
|------|------|
| 逻辑聚合 / GROUP BY | `engine-project/src/main/java/edu/sustech/cs307/logicalOperator/LogicalAggregateOperator.java` |
| 物理聚合 | `engine-project/src/main/java/edu/sustech/cs307/physicalOperator/AggregateOperator.java` |
| ORDER BY（若有） | `engine-project/src/main/java/edu/sustech/cs307/logicalOperator/LogicalSortOperator.java`、`physicalOperator/SortOperator.java` |
| 聚合输出 | `engine-project/src/main/java/edu/sustech/cs307/tuple/AggregateTuple.java` |
| 测试 | `engine-project/src/test/java/system/AggregateOrderByTest.java`、`AdvancedFeaturesTest.java` |

**输入：**

```sql
select max(t.age) from t;
```

**预期：`21`**

**输入：**

```sql
select t.age, count(*) from t group by t.age;
```

**预期 4 组：age 18→10, 19→9, 20→8, 21→8**

**可能提问 & 直接答案**（PDF §2.2 聚合）

**问：GROUP BY 和 MAX/COUNT 在你们引擎里怎么实现？**

**答：** 只要 SELECT 含聚合函数或 GROUP BY，`LogicalPlanner` 就建 `LogicalAggregateOperator` 而不是 Project。物理层 `AggregateOperator` 在 `evaluateAggregations()` 里一次性读尽子算子所有行，用 `LinkedHashMap<String, GroupAccumulator>`：对每行根据 GROUP BY 列拼出 groupKey，同 key 的行累加到同一 accumulator，分别维护 COUNT/MAX/MIN 等。扫描结束后每个 group 转成一行 `AggregateTuple` 输出。例如 `group by t.age` 会得到 age=18/19/20/21 四组，每组带 count 或 max(gpa)。

**问：没有 GROUP BY 的 `select max(t.age)` 输出几行？ORDER BY 在哪一层？**

**答：** 无 GROUP BY 时 groupKey 恒为 `""`，全表视为 **一组**，只输出 **一行** max 值（我们数据里 max(age)=21）。若有 ORDER BY，逻辑层在 Aggregate **外面** 包 `LogicalSortOperator`，物理层对应 `SortOperator` 对聚合结果做全量排序后再向上输出。



---

### 步骤 10：JOIN

**对应源码 / 文件**：

| 层次 | 路径 |
|------|------|
| 逻辑 JOIN | `engine-project/src/main/java/edu/sustech/cs307/logicalOperator/LogicalJoinOperator.java` |
| 物理 NLJ | `engine-project/src/main/java/edu/sustech/cs307/physicalOperator/NestedLoopJoinOperator.java` |
| ON/WHERE 过滤 | `engine-project/src/main/java/edu/sustech/cs307/physicalOperator/FilterOperator.java` |
| 连接行 | `engine-project/src/main/java/edu/sustech/cs307/tuple/JoinTuple.java` |
| 计划构建 | `engine-project/src/main/java/edu/sustech/cs307/optimizer/LogicalPlanner.java`（JOIN 分支） |
| 测试 | `engine-project/src/test/java/system/NestedLoopJoinTest.java` |
| 演示数据 | `engine-project/demo/defense_seed.sql`（表 `dept` 3 行） |

**输入：**

```sql
select t.id, t.name, dept.dname from t join dept on t.id = dept.did where t.age > 18;
```

**预期**：至少 id=2, b, math 一行。

**话术**：Nested Loop Join，O(n×m)。

**可能提问 & 直接答案**（PDF Nested Loop Join）

**问：Nested Loop Join 在你们代码里怎么实现？复杂度多少？**

**答：** `LogicalPlanner` 对 JOIN 建左深树：左子树是已构建的 FROM+JOIN 部分，每个 JOIN 节点右 child 是新表的 `LogicalTableScanOperator`，ON 条件保存在 Join 节点。`PhysicalPlanner.handleJoin` 生成 `NestedLoopJoinOperator` 包左右物理子树，并在 Join **外面** 再包一层 `FilterOperator` 执行 ON 等值条件（以及外层 WHERE）。NLJ 的状态机：取左表一行 → 右表从头扫到尾 → 每对候选组合成 `JoinTuple` → Filter 过滤 ON/WHERE → 输出匹配行。左表换行后右表 **重新从头扫描**。时间复杂度 **O(n×m)**，数据量大时慢，但实现清晰，满足作业 equi-join 要求。

**问：为什么 ON 条件不在 NestedLoopJoinOperator 内部判断？**

**答：** 这是本框架的设计拆分：Join 算子负责产生 **候选行对**（左一行 × 右一行），谓词评估统一交给 `FilterOperator` + `ExpressionEvaluator`。这样 JOIN 和 WHERE 可以共用同一套表达式求值逻辑，PhysicalPlanner 对 Join 的处理也更统一。



---

### 步骤 11：IN / EXISTS / ALTER

**对应源码 / 文件**：

| 功能 | 路径 |
|------|------|
| IN / EXISTS / NOT IN | `engine-project/src/main/java/edu/sustech/cs307/optimizer/ExpressionEvaluator.java` |
| 相关子查询外层行 | `engine-project/src/main/java/edu/sustech/cs307/tuple/CorrelatedTuple.java` |
| ALTER ADD/DROP COLUMN | `engine-project/src/main/java/edu/sustech/cs307/logicalOperator/ddl/AlterTableExecutor.java` |
| 删列时删索引 | `engine-project/src/main/java/edu/sustech/cs307/system/DBManager.java`（`dropColumn`）、`IndexManager.java`（`dropIndexesOnColumn`） |
| 测试 | `engine-project/src/test/java/system/AdvancedFeaturesTest.java` |

**输入：**

```sql
select t.id from t where exists (select 1 from dept where dept.did = t.id);
```

**预期 3 行：id 1, 2, 3**

**输入（可选）：**

```sql
alter table t add column remark char;
describe t;
alter table t drop column remark;
```

**可能提问 & 直接答案**

**问：EXISTS 子查询怎么实现？**

**答：** `ExpressionEvaluator` 遇到 EXISTS 时，会为子查询构建一套独立的逻辑/物理计划。因为是 **相关子查询**（如 `dept.did = t.id`），内层扫描时需要外层当前行的列值，框架用 `CorrelatedTuple` 把外层 tuple 的列合并进内层可见 schema，再对内层计划执行 `hasNext()`：只要内层 **能找出一行**，EXISTS 谓词就为 true，外层 Filter 放行当前行。NOT IN、IN 列表等同理在 ExpressionEvaluator 里分支处理。

**问：ALTER TABLE 支持什么？删列时索引怎么办？**

**答：** 我们实现了 **ADD COLUMN** 和 **DROP COLUMN**（`AlterTableExecutor`），不支持 RENAME、MODIFY 等。ADD 会扩展 `TableMeta` 列定义和 record 定长，老行对新列填默认值/空值。DROP 时 `DBManager.dropColumn` 先调 `indexManager.dropIndexesOnColumn` **删除该列上的所有索引**，再从 meta 移除列并重算 record 长度。



---

### 步骤 12：Task 3 + 优化器（Advance 生死线）

**对应源码 / 文件**：

| 功能 | 路径 |
|------|------|
| **优化器（Advance 考点）** | `engine-project/src/main/java/edu/sustech/cs307/optimizer/IndexScanOptimizer.java` |
| 逻辑 IndexScan | `engine-project/src/main/java/edu/sustech/cs307/logicalOperator/LogicalIndexScanOperator.java` |
| 物理 IndexScan | `engine-project/src/main/java/edu/sustech/cs307/physicalOperator/BPlusTreeIndexScanOperator.java` |
| B+ 树 API | `engine-project/src/main/java/edu/sustech/cs307/index/BPlusTreeIndex.java` |
| B+ 树节点实现 | `engine-project/src/main/java/edu/sustech/cs307/index/bptree/BPlusTree.java` |
| CREATE / DROP INDEX | `engine-project/src/main/java/edu/sustech/cs307/logicalOperator/ddl/CreateIndexExecutor.java`、`DropIndexExecutor.java` |
| 索引生命周期 | `engine-project/src/main/java/edu/sustech/cs307/system/IndexManager.java` |
| SHOW INDEX（正则解析） | `engine-project/src/main/java/edu/sustech/cs307/optimizer/LogicalPlanner.java` → `DBManager.showIndex` |
| 索引元数据 | `engine-project/src/main/java/edu/sustech/cs307/meta/IndexMeta.java` |
| 测试 | `engine-project/src/test/java/system/IndexTest.java` |

**输入：**

```sql
create index idx_t_id on t (id);
explain select t.id from t where t.age > 18;
explain select t.id from t where t.id = 5;
```

**预期**：

- 第一条仍是 `TableScanOperator` + Filter
- 第二条变为 `LogicalIndexScanOperator`

**输入：**

```sql
show index idx_t_id;
select t.id, t.name from t where t.id = 5;
```

**可能提问 & 直接答案**（PDF §2.2 优化器 ⚠️ **答错 Advance 没分** + Task 3 索引 Q&A）

**问：你们的「查询优化器」做了什么？请用刚才两条 EXPLAIN 说明不同 SQL 不同计划。**

**答：** 我们的优化器是逻辑层的 **`IndexScanOptimizer.tryOptimizeFilterScan`**，在 `LogicalPlanner.handleSelect` 建完 Filter 之后调用。它 **只有一条规则**：若当前子树恰好是 `LogicalFilterOperator` → `LogicalTableScanOperator`（单表、无 JOIN），且 WHERE 能剥成 **单列等值** `col = 常量`，且该列在 meta JSON 里有 B+ 树索引，就把 Filter+Scan **整棵替换**为 `LogicalIndexScanOperator`（Filter 被吸收，不再单独出现）。刚才演示：`explain ... where t.age > 18` 是范围条件，不匹配，仍是 Filter+TableScan；`explain ... where t.id = 5` 在 `create index` 之后变成 IndexScan。这就是 PDF 要求的「不同 SQL 生成不同计划」。我们 **没有** cost-based 优化、没有 join reorder；范围谓词虽在 `BPlusTreeIndex` 有 Range API，但 Optimizer **未接**，所以 `age>18` 仍 SeqScan+Filter，答辩应主动说明这是未做部分。

**问：IndexScan 在物理层怎么执行？JOIN 后能 IndexScan 吗？**

**答：** `PhysicalPlanner.handleIndexScan` → `BPlusTreeIndexScanOperator`。`Begin()` 里调 `BPlusTreeIndex.EqualTo(lookupValue)` 从 B+ 树根下沉到叶找到键，得到 **RID**，再 `GetRecord(rid)` 包装成 `TableTuple`；等值查找最多输出一行。JOIN 后 Filter 的 child 是 Join 树而非单表 TableScan，**模式不匹配**，Optimizer 不会替换，这是当前实现的局限。

**问：CREATE INDEX 时发生什么？索引里存什么？SHOW INDEX 干什么？**

**答：** `CreateIndexExecutor` → `IndexManager.createIndex`：先在 `meta_data.json` 写入 `IndexMeta`，再 `new BPlusTreeIndex()` 放入内存 Map，然后 **`rebuildIndex` 对表做全表 SeqScan**，每行取索引列值 `insert(key, rid)`。索引项是 **键 = 列值，值 = RID(pageNum, slotNum)**，不存整行数据。`SHOW INDEX idx` 调 `printTree()` 打印 B+ 树各层节点结构，答辩用来证明 Task 3。B+ 树在 **内存**；重启或 `restoreFromSnapshot` 后靠 meta JSON + `loadIndexes()` 全表重建。

**问：INSERT/UPDATE/DELETE 如何维护索引？**

**答：** DML 算子在写堆表后调 `IndexManager`：`onInsert` 对每个索引 `insert(key,rid)`；`onUpdate` 若索引列值变了则 `delete(oldKey)` + `insert(newKey,rid)`；`onDelete` 对每个索引 `delete(key)`。保证堆表和 B+ 树一致。



---

### 步骤 13：Task 4 — COMMIT / ROLLBACK

**对应源码 / 文件**：

| 功能 | 路径 |
|------|------|
| **事务核心（Task 4 考点）** | `engine-project/src/main/java/edu/sustech/cs307/system/TransactionManager.java` |
| 快照 / 刷盘 / 恢复 | `engine-project/src/main/java/edu/sustech/cs307/system/DBManager.java`（`persistRuntimeState`、`restoreFromSnapshot`） |
| 恢复前清 cache | `engine-project/src/main/java/edu/sustech/cs307/storage/BufferPool.java`（`clearAllPages`、`FlushAllPages`） |
| BEGIN 后 INSERT 演示 | `engine-project/src/main/java/edu/sustech/cs307/physicalOperator/InsertOperator.java` |
| SQL 路由 | `engine-project/src/main/java/edu/sustech/cs307/optimizer/LogicalPlanner.java`（BEGIN/COMMIT/ROLLBACK） |
| 测试 | `engine-project/src/test/java/system/TransactionManagerTest.java` |
| 快照目录 | 系统 temp：`cs307-txn-*`（`TransactionManager.createSnapshot` 创建） |

**输入：**

```sql
begin;
insert into t (id, name, age, gpa) values (99, 'txn', 22, 3.99);
select t.id from t where t.id = 99;
commit;
select t.id from t where t.id = 99;

begin;
insert into t (id, name, age, gpa) values (100, 'rb', 23, 2.0);
rollback;
select t.id from t where t.id = 100;
```

**预期**：99 在；100 无。

**可能提问 & 直接答案**（PDF Task 4 ⚠️ **答错 Task 4 没分**）

**必问 1：Explain how to design snapshot in begin command.（BEGIN 的快照怎么设计？）**

**答：** 我们 **没有实现 WAL/undo log**，而是用 **文件系统级整库快照** 实现简化事务。用户执行 `BEGIN` 时，`TransactionManager.begin()` 先检查是否已在事务中（是则抛 `TransactionAlreadyActive`），然后调用 `dbManager.persistRuntimeState()`：把 BufferPool 里所有 dirty 页 Flush、更新 disk manager meta、保存 `meta_data.json`，保证拍快照前 **磁盘与内存一致**。接着 `Files.createTempDirectory("cs307-txn-")` 创建临时目录，**递归复制** 整个 `CS307-DB/`（含 meta、各表 data）到该目录，路径存为 `transactionSnapshot`，并设 `inTransaction=true`、清空 savepoint 栈。之后事务内的 DML 都直接写在这个工作目录上；若 ROLLBACK，就用这份拷贝 **覆盖回来**。

**必问 2：Explain if executing commit command, what happens in physical and logical structure.（COMMIT 时逻辑/物理发生什么？）**

**答：** **逻辑上**：`TransactionManager.commit()` 调 `dbManager.persistRuntimeState()` 后，执行 `cleanupTransaction()`：设 `inTransaction=false`，删除 `transactionSnapshot` 目录，并删除栈里所有 savepoint 快照目录，savepoint 栈清空。事务结束，不能再 ROLLBACK 到 BEGIN 前。**物理上**：`persistRuntimeState()` 会对 BufferPool 执行 **FlushAllPages**，把事务期间修改的 dirty 页（INSERT/UPDATE/DELETE 改的 data 页）写回 `CS307-DB/表名/data`，同时持久化 meta JSON 和 disk manager 元数据。事务内的修改在此刻 **永久落盘**。COMMIT 不是把 snapshot 拷回去，而是 **刷盘 + 丢弃回滚点**。

**问：本步 ROLLBACK 演示背后发生了什么？COMMIT 后再 ROLLBACK 呢？**

**答：** 第二个 BEGIN 里 INSERT id=100 后，`ROLLBACK` 调 `restoreFromSnapshot(transactionSnapshot)`：先 **`bufferPool.clearAllPages()`** 清空内存页缓存（避免旧 cache 与恢复后磁盘不一致），清空 DB 根目录内容，从 BEGIN 时快照 **整目录 copy 回来**，再 `reloadFilePagesFromDisk`、`metaManager.reloadFromJson()`、`indexManager.loadIndexes()`。所以 id=100 消失。若已经 COMMIT，快照目录已删，`rollback()` 发现 `!inTransaction` 直接 return，**无效**。



---

### 步骤 14：SAVEPOINT（PDF 要求能讲，建议彩排敲过）

**对应源码 / 文件**：

| 功能 | 路径 |
|------|------|
| SAVEPOINT / ROLLBACK TO | `engine-project/src/main/java/edu/sustech/cs307/system/TransactionManager.java`（`savepoints` 栈、`savepoint`、`rollbackToSavepoint`） |
| 每次 savepoint 前刷盘 | `engine-project/src/main/java/edu/sustech/cs307/system/DBManager.java`（`persistRuntimeState`） |
| 恢复到 savepoint 时刻 | 同上 `restoreFromSnapshot` + `BufferPool.clearAllPages` |
| SQL 解析 | `engine-project/src/main/java/edu/sustech/cs307/optimizer/LogicalPlanner.java` |
| 测试 | `engine-project/src/test/java/system/TransactionManagerTest.java` |

**输入：**

```sql
begin;
insert into t (id, name, age, gpa) values (200, 'sp1', 20, 3.0);
savepoint sp_a;
insert into t (id, name, age, gpa) values (201, 'sp2', 21, 3.1);
rollback to savepoint sp_a;
select t.id from t where t.id in (200, 201);
commit;
```

**预期**：只有 id=200
**可能提问 & 直接答案**（PDF 必问 3：**Explain your design of savepoint and rollback**）

**问：SAVEPOINT 和 ROLLBACK TO SAVEPOINT 怎么设计？**

**答：** `SAVEPOINT name` 在 **已处于事务中** 时调用：再次 `persistRuntimeState()` 刷盘，然后 `createSnapshot()` 拍第二个（或第 N 个）目录拷贝，把 `(savepointName, snapshotPath)` **压入栈** `savepoints`（Deque，栈顶是最近创建的 savepoint）。`ROLLBACK TO SAVEPOINT name` 时，从栈顶开始 pop，直到找到名为 name 的 entry；pop 过程中 **不是目标** 的中间 savepoint，其快照目录会被 **delete** 丢弃。找到目标后，调 `restoreFromSnapshot(目标.snapshot)` 把 DB 恢复到 **savepoint 时刻** 的状态（同样先 clearAllPages 再 copy），然后把 **目标 savepoint 重新 push 回栈顶**——它仍然有效，还可以再次 ROLLBACK TO。本步演示：sp_a 之后 INSERT 的 id=201 被回滚掉，id=200 保留。

**问：ROLLBACK（不带 savepoint）和 RELEASE SAVEPOINT 呢？为何 restore 前要 clearAllPages？**

**答：** 普通 `ROLLBACK` 恢复到 **BEGIN 时** 的 `transactionSnapshot`，不是某个 savepoint，然后 `cleanupTransaction()` 结束整个事务。`RELEASE SAVEPOINT name` 只 **删除** 该 savepoint 的快照目录，**不改变** 当前 DB 数据；栈上其它 entry 顺序恢复。restore 前必须 `clearAllPages()`，因为 BufferPool 里可能还 pin 着或缓存着 **恢复前** 的旧页内容；若不清，读路径可能 hit 错误 frame，导致内存与恢复后的磁盘不一致。



---

### 步骤 15：Task 5 收尾（30 秒）

**对应源码 / 文件**：

| 功能 | 路径 |
|------|------|
| CLI 主循环 / 异常捕获 | `engine-project/src/main/java/edu/sustech/cs307/DBEntry.java` |
| 异常类型 | `engine-project/src/main/java/edu/sustech/cs307/exception/DBException.java`、`ExceptionTypes.java` |
| 语句结束 flush | `engine-project/src/main/java/edu/sustech/cs307/storage/BufferPool.java` |
| 全量测试 | `engine-project/pom.xml`（`mvn test`） |
| 冒烟脚本 | `engine-project/demo/run_demo.sh`、`demo/presentation.sql` |
| 端到端测试 | `engine-project/src/test/java/system/PresentationDemoTest.java` |

**操作**：可演示异常 SQL 或口头说 `mvn test -q` 全过。

```sql
describe not_exist;
```

**预期**：ERROR 日志，**程序不退出**，仍出现 `CS307-DB>`

**收尾话术**：

> 以上是按 Project2 PDF Task 1–5 的演示；CLI 异常不崩溃；测试与实现细节见仓库文档。谢谢老师。

**退出程序**：

```text
exit
```

**可能提问 & 直接答案**（PDF Task 5）

**问：SQL 执行出错为什么 CLI 不退出？**

**答：** `DBEntry.main` 的主循环在每条 SQL 外包了 try-catch。若 `LogicalPlanner` 或算子执行抛出 `DBException`（如表不存在、非法 SQL），会 `Logger.error` 打印异常 message 和 stack trace，然后 **继续 while 循环**，再次显示 `CS307-DB>` 等待输入。这满足 PDF Task 5 和 DDL 部分「失败也不影响程序继续运行、应有适当日志」的要求。生产环境可以只打印简短错误，我们答辩版保留了 stack trace 方便调试。

**问：PDF 要求修改 real-time 写盘，你们怎么保证 durability？**

**答：** 每条 SQL 在 `DBEntry` 执行成功后都会调用 `dbManager.getBufferPool().FlushAllPages("")`，把该语句期间标记为 dirty 的页写回磁盘文件。事务的 BEGIN/SAVEPOINT 拍快照前、COMMIT 提交前，也会通过 `persistRuntimeState()` 做同样的 Flush + meta 持久化。所以是 **语句级** flush，不是每删一行 flush 一次，但每条用户命令结束后数据都会落盘。

**问：如何证明实现正确？**

**答：** 答辩前在 `engine-project` 目录运行 `mvn test -q`，包含框架自带的 LRU/Clock/BufferPool/Transaction 测试，以及我们补充的 IndexTest、JoinTest、AggregateTest、PresentationDemoTest 等；全部通过后再现场演示。也可口头说明：Task 1–4 对应测试类见 `DEFENSE.md` 测试表。



---

### 4.1 改库步骤与 baseline 提醒

| 步骤 | 改库内容 | 之后别再用 |
|------|----------|------------|
| 7 UPDATE | id=1 name 变 | 原 name=`a` |
| 8 DELETE | 全表 34 行 | count=35 |
| 12 CREATE INDEX | 建 idx_t_id | 无索引的 EXPLAIN |
| 13–14 事务 | 可能多 id=99 等 | 纯净 35 行 |

**统一救场**：`CS307-DB>` 输入 **`reset`**，或退出后重跑 `./demo/run_defense.sh --cli`。

---

## 5. 救场与常见坑

| 现象 | 原因 | 处理 |
|------|------|------|
| 进不了 `CS307-DB>` | 没加 `--cli` 或 mvn 失败 | 见 **§0.3–0.4** |
| count 不是 31 | 没灌 seed 或中间 UPDATE/DELETE 了 | `reset` 或 `./demo/run_defense.sh --cli` |
| count 不是 35 | 删过行、跑过 demo.sh、或事务 INSERT 了 | 同上 |
| `Permission denied` | 脚本无执行权限 | `chmod +x demo/*.sh` |
| EXPLAIN 没有 Filter | SQL 没写 WHERE | 正常 |
| IndexScan 没出现 | 没建索引 / 不是等值条件 | 先 `create index`，用 `id = 常数` |
| Netty Unsafe 警告 | 依赖库 | 可忽略 |
| 类型名不是 VARCHAR | 框架用 char | 「语义等价定长字符串」 |
| 老师要现场改代码 | 指定 Task 负责人上 |

---

## 附录：与 PDF 样例 SQL 的对照

PDF 第 2 页 Data Preparation 原始 6 行 + 三条查询仍可在灌数后执行：

```sql
select * from t where t.age = 19;          -- 9 行（35 行数据集）
update t set t.name = 'apple' where t.id = 1;
select t.id, t.name from t where t.age > 18;  -- 24 行（非 PDF 仅 2 行的样例）
```

**一键跑通 PDF 全部 feature（含事务、索引、JOIN）**：

```bash
cd engine-project && ./demo/run_demo.sh
```

（`run_demo.sh` 跑完 `presentation.sql` 后 COMMIT 了 id=99，全表 count 可能为 36；**交互答辩用 `run_defense.sh`**。）

---

*文档版本：2026-05-31，§4 每步 Q&A 为段落式完整答案 + 对应源码路径*
