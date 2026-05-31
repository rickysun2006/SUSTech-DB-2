# CS307 Project 2 答辩文档（Defense Guide）

> **用途**：团队内部答辩准备、队友同步、第 15 周课堂演示与 Q&A 复习。  
> **项目路径**：`engine-project/`  
> **数据目录**：`engine-project/CS307-DB/`  
> **演示脚本**：`engine-project/demo/presentation.sql`（35 条 SQL）  
> **最后更新**：2026-05-25

---

## 目录

1. [项目总览与计分规则](#1-项目总览与计分规则)
2. [系统整体架构](#2-系统整体架构)
3. [目录与模块地图](#3-目录与模块地图)
4. [如何运行与演示](#4-如何运行与演示)
5. [Task 1：存储管理（20 分）](#5-task-1存储管理20-分)
6. [Task 2：查询处理（60 分）](#6-task-2查询处理60-分)
7. [Task 3：索引（10 分，进阶）](#7-task-3索引10-分进阶)
8. [Task 4：事务（8 分，进阶）](#8-task-4事务8-分进阶)
9. [Task 5：演示（10 分）](#9-task-5演示10-分)
10. [实现完成度与已知缺口](#10-实现完成度与已知缺口)
11. [答辩 Q&A 题库（按 Task 分类）](#11-答辩-qa-题库按-task-分类)
12. [建议演示流程（6–8 分钟）](#12-建议演示流程68-分钟)
13. [团队分工建议](#13-团队分工建议)
14. [测试与验收命令](#14-测试与验收命令)
15. [术语表](#15-术语表)
16. [附录：一条 SQL 的完整执行路径](#16-附录一条-sql-的完整执行路径)

---

## 1. 项目总览与计分规则

### 1.1 项目目标

本项目要求基于 Java 框架实现一个**简易数据库引擎（DBMS Kernel）**，涵盖：

- SQL 解析
- 逻辑算子 / 物理算子
- 存储层（磁盘 I/O、页缓存、页替换）
- 查询优化（索引扫描）
- 事务（snapshot + savepoint）
- 命令行交互与演示

教学导向：从「会用数据库」转向「能构建数据库内核」。

### 1.2 分值结构

| 类别 | 分值 | 包含内容 |
|------|------|----------|
| **基础部分** | 80 分 | Task 1 (20) + Task 2 基础 (50) + Task 5 (10) |
| **进阶部分** | 20 分 | Task 2 进阶 (10) + Task 3 索引 (10) |
| **事务** | 8 分 | Task 4（溢出只能进入进阶部分） |
| **PR 修框架 Bug** | 可换进阶分 | 需向官方仓库提 PR |

**溢出规则**：

- Task 2 进阶与 Task 3 之间最多互相溢出 **5 分**
- Task 4 的 8 分只能溢出到进阶部分

### 1.3 答辩 Q&A 的「一票否决」规则（极其重要）

作业原文规定：

> 答辩环节包括选择题、设计说明、现场改代码等。  
> **若回答错误，该部分及相关的基础/进阶要求不得分。**

**团队必须做到**：

- 每人至少**深入掌握 1–2 个 Task**，能脱稿讲解
- 不要背诵代码行号，要理解**设计意图与数据流**
- 对未实现功能（如 DELETE）要诚实说明，避免编造

### 1.4 数据准备要求

答辩前需至少一张表、**30 行以上**测试数据。本仓库 `demo/presentation.sql` 已向表 `t` 插入 **35 行**，满足要求。

---

## 2. 系统整体架构

### 2.1 分层架构图

```
┌─────────────────────────────────────────────────────────┐
│  用户层：DBEntry（交互 CLI）/ DemoRunner（批量演示）      │
└───────────────────────────┬─────────────────────────────┘
                            │ SQL 字符串
┌───────────────────────────▼─────────────────────────────┐
│  解析与计划层：LogicalPlanner + JSQLParser                 │
│  - DDL → 各类 Executor（CreateTable / Explain / ...）    │
│  - DML/DQL → 逻辑算子树                                  │
│  - 优化：IndexScanOptimizer                                │
└───────────────────────────┬─────────────────────────────┘
                            │ LogicalOperator 树
┌───────────────────────────▼─────────────────────────────┐
│  物理计划层：PhysicalPlanner                               │
│  - 逻辑算子 → 物理算子（SeqScan / Filter / Join / ...）   │
└───────────────────────────┬─────────────────────────────┘
                            │ PhysicalOperator（Volcano 迭代器）
┌───────────────────────────▼─────────────────────────────┐
│  执行层：算子 Begin / hasNext / Next / Current / Close    │
└───────────────────────────┬─────────────────────────────┘
                            │
┌───────────────────────────▼─────────────────────────────┐
│  系统层：DBManager                                         │
│  - MetaManager（表/列/索引元数据）                         │
│  - RecordManager（记录文件读写）                           │
│  - IndexManager（B+ 树索引）                             │
│  - TransactionManager（事务 snapshot）                   │
└───────────────────────────┬─────────────────────────────┘
                            │
┌───────────────────────────▼─────────────────────────────┐
│  存储层：BufferPool + DiskManager（Task 1 核心）           │
│  - 页缓存、pin/unpin、LRU/Clock 替换                       │
│  - 磁盘文件 CS307-DB/                                    │
└─────────────────────────────────────────────────────────┘
```

### 2.2 Volcano 迭代器模型（答辩必讲）

所有物理算子实现统一接口：

- `Begin()`：初始化
- `hasNext()`：是否还有下一行
- `Next()`：前进到下一行
- `Current()`：当前行（Tuple）
- `Close()`：释放资源

**关键理解**：不是「SeqScan 扫完 35 行 → Filter 再过滤 35 行」，而是**外层算子每次向里层要一行**（拉取模型 / Pipeline）。

典型 `SELECT ... WHERE ...` 算子嵌套：

```
ProjectOperator          ← 最外层，DBEntry 循环驱动
  └── FilterOperator     ← 条件过滤（仅当 SQL 有 WHERE 时存在）
        └── SeqScanOperator  ← 从磁盘逐行读取
```

### 2.3 逻辑计划 vs 物理计划

| 概念 | 含义 | 谁生成 | 典型输出 |
|------|------|--------|----------|
| **逻辑计划** | 「要做什么」 | `LogicalPlanner` | EXPLAIN 打印的内容 |
| **物理计划** | 「怎么做」 | `PhysicalPlanner` | 实际执行的算子类 |

示例：

```sql
EXPLAIN SELECT t.id, t.name FROM t WHERE t.age > 18;
```

```
ProjectOperator(selectItems=[t.id, t.name])
LogicalFilterOperator(condition = t.age > 18)
TableScanOperator(table = t)
```

执行时 `TableScanOperator` 对应物理算子 `SeqScanOperator`。

---

## 3. 目录与模块地图

### 3.1 仓库结构

```
SUSTech-DB-2/
├── DEFENSE.md                 ← 本文档
├── project2.md                ← 作业要求原文
└── engine-project/
    ├── pom.xml
    ├── CS307-DB/              ← 运行时数据（持久化，勿随意删）
    │   ├── meta/meta_data.json
    │   ├── t/data
    │   └── dept/data
    ├── demo/
    │   ├── presentation.sql   ← 35 条演示 SQL
    │   ├── run_demo.sh
    │   └── PRESENTATION.md
    └── src/main/java/edu/sustech/cs307/
        ├── DBEntry.java       ← 交互 CLI 入口
        ├── DemoRunner.java    ← 批量演示入口
        ├── optimizer/         ← LogicalPlanner, PhysicalPlanner, IndexScanOptimizer, ExpressionEvaluator
        ├── logicalOperator/   ← 逻辑算子 + DDL Executor
        ├── physicalOperator/  ← 物理算子
        ├── system/            ← DBManager, RecordManager, TransactionManager, IndexManager
        ├── storage/           ← BufferPool, DiskManager, Page, LRU/Clock
        ├── record/            ← Record, RID, RecordFileHandle, BitMap
        ├── tuple/             ← TableTuple, ProjectTuple, JoinTuple, ...
        ├── meta/              ← MetaManager, TableMeta, ColumnMeta, IndexMeta
        ├── index/             ← BPlusTreeIndex, BPlusTree
        ├── value/             ← Value, ValueType, ValueComparer
        └── exception/         ← DBException, ExceptionTypes
```

### 3.2 核心类职责速查

| 类 | 职责 |
|----|------|
| `DBEntry` | 读用户 SQL → 调 Planner → 执行物理算子 → 打印结果 |
| `LogicalPlanner` | JSQLParser 解析；构建逻辑算子树；DDL 分发到 Executor |
| `PhysicalPlanner` | 逻辑算子 → 物理算子 |
| `IndexScanOptimizer` | `Filter+TableScan` 且 `col=常量` 且有索引 → `IndexScan` |
| `PlanPrinter` | EXPLAIN 格式化输出 |
| `SeqScanOperator` | 全表扫描：page → slot → Record → TableTuple |
| `FilterOperator` | WHERE 条件过滤 |
| `ProjectOperator` | SELECT 列投影 |
| `AggregateOperator` | COUNT / MAX / MIN / GROUP BY |
| `SortOperator` | ORDER BY |
| `NestedLoopJoinOperator` | 嵌套循环连接 |
| `BPlusTreeIndexScanOperator` | 索引等值查找 → RID → 读行 |
| `BufferPool` | 页缓存；FetchPage / unpin / Flush |
| `LRUReplacer` / `ClockReplacer` | 页替换算法 |
| `TransactionManager` | BEGIN / COMMIT / ROLLBACK / SAVEPOINT |
| `MetaManager` | 表结构 JSON 持久化 |
| `IndexManager` | B+ 树创建、加载、INSERT/UPDATE 维护 |

---

## 4. 如何运行与演示

### 4.1 环境要求

- JDK 17+
- Maven
- 项目根目录下需存在 `engine-project/CS307-DB/`（首次运行会自动创建）

### 4.2 交互式 CLI（答辩现场手动敲 SQL）

```bash
cd engine-project
mvn -q compile exec:java
```

期望输出：

```
Hello, This is CS307-DB!
Initializing...
CS307-DB>
```

输入 `exit` 退出。

> **注意**：`pom.xml` 默认 mainClass 为 `DBEntry`。批量演示需用 `run_demo.sh`。

### 4.3 一键演示脚本（推荐答辩前彩排）

```bash
cd engine-project
chmod +x demo/run_demo.sh
./demo/run_demo.sh
```

等价于：

```bash
mvn -q compile exec:java \
  -Dexec.mainClass=edu.sustech.cs307.DemoRunner \
  -Dexec.args="demo/presentation.sql"
```

成功标志：`Demo script finished successfully (35 statements).`

### 4.4 数据持久化说明

- 数据保存在 `CS307-DB/`，**重启程序不会清空**
- 若 `CREATE TABLE t` 报 `TABLE_ALREADY_EXIST`，说明表已存在，可跳过建表或 `DROP TABLE t`
- 若要完全重置：`exit` 退出 CLI 后 `rm -rf engine-project/CS307-DB`

### 4.5 常见问题

| 现象 | 原因 | 处理 |
|------|------|------|
| 自动跑 demo 而非 CLI | 用了 DemoRunner 或未改 pom | 用 `mvn exec:java` 不加 DemoRunner |
| 表已存在 | 之前跑过 demo | 直接用现有表，或 drop 后重建 |
| 电脑发热 | JVM + 512MB BufferPool 常驻 | 不用时 `exit` 退出 |
| Netty Unsafe 警告 | 依赖库警告 | 可忽略，不影响功能 |

---

## 5. Task 1：存储管理（20 分）

### 5.1 作业要求

| 子项 | 分值 | 要求 |
|------|------|------|
| LRU | 10 | 实现 `LRUReplacer` 的 `Victim()`、`Pin()`、`Unpin()`，通过 `LRUReplacerTest` |
| Clock | 10 | 实现 `ClockReplacer`，通过 `ClockReplacerTest` |

### 5.2 我们实现了什么

#### 5.2.1 BufferPool（页缓存）

- **位置**：`storage/BufferPool.java`
- **池大小**：`DBEntry.POOL_SIZE = 256 * 512` 帧 × 4KB/页 ≈ **512MB**
- **核心方法**：
  - `FetchPage(PagePosition)`：取页；命中则 pin++；未命中则 `find_victim_page()` 腾帧后从磁盘读入
  - `unpin_page(position, is_dirty)`：pin_count--；为 0 时 `replacer.Unpin()`
  - `FlushPage` / `FlushAllPages`：脏页写回磁盘

#### 5.2.2 LRU 算法

- **位置**：`storage/replacer/LRUReplacer.java`
- **数据结构**：
  - `pinnedFrames`：正在使用的帧，**不可被淘汰**
  - `unpinnedFrames` + `LRUList`：可淘汰帧；链表**头部 = 最久未使用**
- **Pin(frameId)**：帧开始使用 → 从 LRU 链表移除 → 加入 pinned
- **Unpin(frameId)**：帧用完 → 从 pinned 移到 unpinned → 加到 LRU 链表**末尾**（最近使用）
- **Victim()**：从 LRU 链表**头部**取 frameId 作为牺牲页

#### 5.2.3 Clock 算法

- **位置**：`storage/replacer/ClockReplacer.java`
- **思路**：环形扫描 + `refBit`（引用位）
  - unpinned 且 ref=1 → 给第二次机会，ref 清 0
  - unpinned 且 ref=0 → 选为 victim
- **接口**：同样实现 `PageReplacer` 的 `Victim/Pin/Unpin`

#### 5.2.4 与查询的关系

BufferPool **不属于任何算子**，是**全库共享**存储层：

```
SeqScan / IndexScan / INSERT / UPDATE
  → RecordFileHandle.FetchPageHandle
    → BufferPool.FetchPage
      → DiskManager.ReadPage（缓存未命中时）
```

### 5.3 答辩标准话术

> Task 1 解决的是「内存装不下所有磁盘页」的问题。BufferPool 把页缓存在内存里；当缓存满时，LRU 在 **unpinned** 的页中选择最久未使用的页淘汰；若该页是 **dirty** 的，淘汰前必须先 **FlushPage** 写回磁盘，保证持久性。正在 **pin** 的页不能被淘汰，否则正在进行的读操作会读到被换走的数据。

### 5.4 典型 Q&A

**Q：pin 和 unpin 是什么？**  
A：pin 表示页正在被使用（引用计数 > 0），不能被淘汰；unpin 表示使用结束，页进入可淘汰候选。

**Q：LRU 和 Clock 区别？**  
A：LRU 精确跟踪使用时间顺序；Clock 用环形队列和引用位近似 LRU，实现更简单、开销更低。

**Q：dirty 页是什么？**  
A：内存中的页被修改过（INSERT/UPDATE），与磁盘不一致；淘汰前必须写回。

### 5.5 测试命令

```bash
cd engine-project
mvn test -Dtest=LRUReplacerTest,ClockReplacerTest,BufferPoolTest
```

---

## 6. Task 2：查询处理（60 分）

Task 2 分为 **基础 50 分** 与 **进阶 10 分**。进阶部分**必须能答 Q&A**，否则进阶 0 分。

---

### 6.1 Task 2 基础（50 分）

#### 6.1.1 表管理与持久化

**作业要求**：

- `CREATE TABLE`，支持 INT / VARCHAR / DOUBLE（框架实际类型名为 `int` / `char` / `float`）
- 表持久化到磁盘，重启后仍存在

**实现**：

- `CreateTableExecutor` → `DBManager.createTable` → `MetaManager` 写 JSON + `RecordManager.CreateFile` 建 `表名/data`
- 元数据：`CS307-DB/meta/meta_data.json`
- 表数据：`CS307-DB/t/data` 等二进制文件

**类型映射（答辩说明）**：

| 作业术语 | 框架实现 |
|----------|----------|
| INT | `INTEGER` / `int` |
| VARCHAR | `CHAR`（定长 64 字节） |
| DOUBLE | `FLOAT`（8 字节 double） |

---

#### 6.1.2 DDL 操作（20 分）

| 命令 | 实现类 | 状态 |
|------|--------|------|
| `SHOW TABLES` | `DBManager.showTables()` | ✅ |
| `DESCRIBE t` | `DescribeTableExecutor` | ✅ |
| `DROP TABLE t` | `DropTableExecutor` | ✅ |
| `EXPLAIN SELECT ...` | `ExplainExecutor` + `PlanPrinter` | ✅ |
| `CREATE TABLE` | `CreateTableExecutor` | ✅ |

**EXPLAIN 流程**：

1. `ExplainExecutor` 取出内层 `SELECT`
2. 调用 `LogicalPlanner.handleSelect` 建逻辑计划（含 `IndexScanOptimizer`）
3. `PlanPrinter.formatPlan` 自顶向下打印

**异常处理**：DDL 失败时抛 `DBException`，`DBEntry` 捕获后打印错误，**不崩溃**，继续接受下一条 SQL。

**演示 SQL**：

```sql
SHOW TABLES;
DESCRIBE t;
EXPLAIN SELECT t.id, t.name FROM t WHERE t.age > 18;
```

---

#### 6.1.3 逻辑算子与物理算子（20 分）

**作业要求**：

- SELECT 投影（任意列，非仅 `*`）
- WHERE：任意列、AND/OR、`= > >= < <=`
- INSERT、UPDATE

**逻辑计划构建顺序**（`LogicalPlanner.handleSelect`）：

```
1. TableScan（FROM 表）
2. Join（若有 JOIN）
3. Filter（若有 WHERE）→ IndexScanOptimizer 尝试优化
4. Aggregate 或 Project（若有聚合/GROUP BY 则 Aggregate，否则 Project）
5. Sort（若有 ORDER BY）
```

**物理算子映射**（`PhysicalPlanner`）：

| 逻辑算子 | 物理算子 |
|----------|----------|
| LogicalTableScanOperator | SeqScanOperator |
| LogicalIndexScanOperator | BPlusTreeIndexScanOperator |
| LogicalFilterOperator | FilterOperator |
| LogicalProjectOperator | ProjectOperator |
| LogicalAggregateOperator | AggregateOperator |
| LogicalSortOperator | SortOperator |
| LogicalJoinOperator | NestedLoopJoinOperator + FilterOperator（ON 条件） |
| LogicalInsertOperator | InsertOperator |
| LogicalUpdateOperator | UpdateOperator |

**Filter 实现要点**：

- `FilterOperator` 循环向子算子要行
- `ExpressionEvaluator.evaluate(tuple, expr, dbManager)` 求值
- 支持比较、AND/OR、IN、EXISTS 等（部分属进阶，见 6.2）

**演示 SQL**：

```sql
SELECT t.id, t.name FROM t WHERE t.age > 18;
SELECT t.id, t.name FROM t WHERE t.age = 19 OR t.gpa > 3.5;
UPDATE t SET t.name = 'updated' WHERE t.id = 1;
```

---

#### 6.1.4 SeqScan 全表扫描（10 分，Q&A 重点）

**作业要求**：理解并能**详细讲解** SeqScan 的实现与执行逻辑。

**实现路径**：

```
LogicalTableScanOperator
  → SeqScanOperator
    → RecordManager.OpenFile(tableName)  // 打开 t/data
    → 遍历 pageNum = 1 .. totalPages
      → FetchPageHandle(pageNum)         // BufferPool 读页
      → 遍历 slotNum，检查 BitMap 是否有效
      → GetRecord(RID)                   // 读槽位字节
      → new TableTuple(...)                // 包装为 Tuple
```

**Record 与 Tuple**：

- 磁盘上一行 = 定长字节（如表 t 每行 88 字节）
- `meta_data.json` 中每列有 **offset**（起始字节）和 **len**（长度）
- `TableTuple.getValue("age")` 按 offset=72 切片，转成整数

**SeqScan 分工**：只负责「递出下一行完整数据」，**不做** WHERE 过滤、**不做**列投影。

**演示 / 讲解**：结合 `CS307-DB/t/data` 说明数据是二进制；`describe t` 看 schema。

---

#### 6.1.5 COUNT 聚合（10 分，Q&A）

**实现**：

- `LogicalAggregateOperator` + `AggregateOperator`
- 支持 `COUNT(*)` 及带 WHERE 的条件计数
- `AggregateOperator` 在 `Begin` 后一次性扫描子算子所有行，按 GROUP BY 键分组统计（HashMap）

**演示 SQL**：

```sql
SELECT count(*) FROM t WHERE t.age >= 18 AND t.gpa >= 3.0;
```

**设计说明**：

- 无 GROUP BY 时，整个结果集视为一组，输出一行计数
- 有 GROUP BY 时，按分组键分别 COUNT/MAX/MIN

---

#### 6.1.6 DELETE（作业提及，本仓库状态）

作业在 1.2 节提到 DELETE 支持，但 `LogicalPlanner` 中仍有注释 `//todo: add condition of handleDelete`。

**当前状态：❌ 未实现 SQL 层 DELETE**

- 存储层 `RecordFileHandle.DeleteRecord` 存在，但未接入 SQL 解析
- **答辩策略**：如实说明未实现；若被问到设计，可答「通过 Filter 定位 RID 后调用 DeleteRecord，并维护索引」

---

### 6.2 Task 2 进阶（10 分，Q&A 必考）

**作业要求一览**：

| 功能 | 状态 | 关键实现 |
|------|------|----------|
| MAX / MIN / GROUP BY | ✅ | `AggregateOperator` |
| ORDER BY | ✅ | `SortOperator` + `ValueComparer` |
| Nested Loop Join（等值连接） | ✅ | `NestedLoopJoinOperator` |
| IN / NOT IN / EXISTS | ✅ | `ExpressionEvaluator` + `CorrelatedTuple` |
| ALTER TABLE（部分） | ✅ | `AlterTableExecutor`（ADD/DROP COLUMN） |
| 查询优化器 | ✅ | `IndexScanOptimizer` |

---

#### 6.2.1 MAX / MIN / GROUP BY / ORDER BY

**算子顺序**：

```
Scan/Join → Filter → Aggregate → Sort → Project（逻辑层 Project 与 Aggregate 互斥构建）
```

**AggregateOperator 设计**：

- 物化聚合：先读尽子算子所有行，写入 `LinkedHashMap<GroupKey, AggState>`
- 支持 `COUNT(*)`、`MAX(col)`、`MIN(col)`
- 输出 `AggregateTuple`

**SortOperator 设计**：

- 物化子算子所有行到内存列表
- 按 `ORDER BY` 列用 `ValueComparer` 排序
- 支持 ASC / DESC

**演示 SQL**：

```sql
SELECT max(t.age) FROM t;
SELECT t.age, count(*) FROM t GROUP BY t.age;
SELECT t.age, max(t.gpa) FROM t GROUP BY t.age ORDER BY t.age;
SELECT t.id, t.name FROM t ORDER BY t.id DESC;
```

---

#### 6.2.2 Nested Loop Join

**算法**：

```
for each row L in 左表:
    for each row R in 右表:
        输出 JoinTuple(L, R)   // 笛卡尔积候选
```

**ON 条件**：由外层 `FilterOperator` 对 `JoinTuple` 应用 ON 表达式（等值连接）。

**代码**：`NestedLoopJoinOperator` + `JoinTuple`

**复杂度**：O(|左| × |右|)，适合小表演示。

**演示 SQL**：

```sql
SELECT t.id, t.name, dept.dname
FROM t JOIN dept ON t.id = dept.did
WHERE t.age > 18;
```

**答辩话术**：

> NLJ 是最基础的连接算法。外层遍历左表每一行，内层重置右表扫描；每对 (L,R) 合并为 JoinTuple，再由 Filter 应用 ON 和 WHERE。优点是实现简单；缺点是大表性能差。工业界会用 Hash Join、Sort-Merge Join 等。

---

#### 6.2.3 IN / NOT IN / EXISTS

**ExpressionEvaluator**（`optimizer/ExpressionEvaluator.java`）：

| 语法 | 处理方式 |
|------|----------|
| `col IN (1,2,3)` | 解析常量列表，逐个比较 |
| `col IN (SELECT ...)` | 执行子查询，收集第一列，再比较 |
| `EXISTS (SELECT ...)` | 子查询有行则 true |
| 相关子查询 | `CorrelatedTuple` 合并外层+内层列，供内层 WHERE 引用外层列 |

**演示 SQL**：

```sql
SELECT t.id, t.name FROM t WHERE t.id IN (1, 3, 5);
SELECT t.id FROM t WHERE t.id NOT IN (2, 4, 6);
SELECT t.id FROM t WHERE EXISTS (SELECT 1 FROM dept WHERE dept.did = t.id);
```

---

#### 6.2.4 ALTER TABLE

**支持**：

```sql
ALTER TABLE t ADD COLUMN remark char;
ALTER TABLE t DROP COLUMN remark;
```

**实现要点**（`AlterTableExecutor` + `DBManager`）：

- ADD：更新 `meta_data.json`、扩展 record 定长、调整 offset
- DROP：删除列元数据、缩小 record；**自动删除该列上的索引**

**演示**：ADD → `DESCRIBE t` → DROP

---

#### 6.2.5 查询优化器（IndexScanOptimizer）

**规则**：当逻辑计划为 `Filter(TableScan)` 且 WHERE 为 **`列 = 常量`**，且该列有 B+ 树索引 → 替换为 `LogicalIndexScanOperator`。

**不会优化的情况**：

- 范围条件 `age > 18`
- 列与列比较 `id = age`
- 索引列不匹配

详见 Task 3。

---

## 7. Task 3：索引（10 分，进阶）

### 7.1 作业要求

- `CREATE INDEX idx ON t(col)` / `DROP INDEX idx`，更新 JSON 元数据
- 内存 B+ 树，可打印节点，支持多索引
- 运行期动态建索引，INSERT/DELETE 维护索引
- 大数据集验证；**理解优化器**（答辩重点）

### 7.2 我们实现了什么

#### 7.2.1 索引元数据

`meta_data.json` 示例：

```json
"indexes": {
  "idx_t_id": {
    "indexName": "idx_t_id",
    "columnName": "id",
    "type": "BTREE"
  }
}
```

#### 7.2.2 B+ 树

- **类**：`index/BPlusTreeIndex.java` → 内部 `BPlusTree<ValueComparable, RID>`
- **键**：索引列的值（Value）
- **值**：RID（pageNum + slotNum），指向表文件中的行
- **操作**：
  - `insert(key, rid)`：INSERT 或建索引时
  - `delete(key)`：UPDATE 改索引列或删行时
  - `EqualTo(value)`：等值查找，返回 RID
  - `printTree()` / `SHOW INDEX`：打印节点结构

#### 7.2.3 IndexManager

- 启动时 `loadIndexes()` 从 meta 加载所有 B+ 树
- `CREATE INDEX` 时：扫描全表建初始索引
- INSERT/UPDATE 时自动 `insert`/`delete` 索引项

#### 7.2.4 索引扫描算子

**BPlusTreeIndexScanOperator** 流程：

```
1. index.EqualTo(lookupValue)  →  RID
2. fileHandle.GetRecord(rid)     →  Record
3. new TableTuple(...)           →  交给上层 Project
```

等值命中时**只读一行**，无需 SeqScan 全表。

#### 7.2.5 优化器与 EXPLAIN 对比

**有索引等值查询**：

```sql
CREATE INDEX idx_t_id ON t (id);
EXPLAIN SELECT t.id, t.name FROM t WHERE t.id = 5;
```

期望计划含 `IndexScanOperator`（或 `LogicalIndexScanOperator` 格式化输出）。

**无索引或范围查询**：

```sql
EXPLAIN SELECT t.id, t.name FROM t WHERE t.age > 18;
```

仍为 `TableScanOperator` + `LogicalFilterOperator`。

### 7.3 答辩标准话术

> 索引是「索引列值 → 行地址 RID」的有序目录。B+ 树保证查找、插入效率。查询优化器在编译期（逻辑计划阶段）识别 `列=常量` 且存在索引的模式，将全表扫描替换为索引扫描，减少 I/O。索引本身在内存中；表数据仍在磁盘，IndexScan 通过 RID 只读取需要的页。

### 7.4 演示 SQL

```sql
CREATE INDEX idx_t_id ON t (id);
SHOW INDEX idx_t_id;
SELECT t.id, t.name FROM t WHERE t.id = 5;
```

### 7.5 测试命令

```bash
mvn test -Dtest=IndexTest
```

`IndexTest` 含 120 行数据与 EXPLAIN 验证 IndexScan。

---

## 8. Task 4：事务（8 分，进阶）

### 8.1 作业要求

- 通过 `TransactionManagerTest`
- 实现 `rollback`、`savepoint`、`rollbackToSavepoint`、`releaseSavepoint`
- Q&A：snapshot 设计、commit 后结构、savepoint/rollback 设计

### 8.2 我们实现了什么

#### 8.2.1 设计概览：目录级 Snapshot

本实现采用 **COPY-ON-BEGIN 目录快照**，而非 InnoDB 式行级 MVCC：

| 命令 | 行为 |
|------|------|
| `BEGIN` | 复制整个 `CS307-DB/` 到临时 snapshot 目录；`inTransaction = true` |
| `COMMIT` | `persistRuntimeState()` 刷盘；删除 snapshot 与 savepoint；`inTransaction = false` |
| `ROLLBACK` | 用 BEGIN 时 snapshot **覆盖**当前 `CS307-DB/`；清空 BufferPool；重载 meta |
| `SAVEPOINT name` | 再拍一次 snapshot，压栈 |
| `ROLLBACK TO SAVEPOINT name` | 恢复到该 savepoint 的 snapshot；该 savepoint 仍保留 |
| `RELEASE SAVEPOINT name` | 删除该 savepoint 的 snapshot，保留更早的 savepoint |

**核心类**：`TransactionManager.java`、`DBManager.restoreFromSnapshot()`、`BufferPool.clearAllPages()`

#### 8.2.2 为何 COMMIT 前要刷盘

`commit()` 调用 `dbManager.persistRuntimeState()`：

- `FlushAllPages`：脏页写回磁盘
- 保证 COMMIT 后数据持久化

#### 8.2.3 为何 ROLLBACK 要 clearAllPages

恢复 snapshot 后，内存中 BufferPool 可能仍缓存**旧页内容**，必须与磁盘一致：

- `BufferPool.clearAllPages()` 清空 pageMap
- `MetaManager.reloadFromJson()`
- `DiskManager.reloadFilePages()`（如实现）

#### 8.2.4 Savepoint 栈语义

- savepoint 用 `Deque<SavepointEntry>` 栈管理
- `ROLLBACK TO sp1` 会弹出 sp1 **之后** 的 savepoint 并删除其 snapshot
- 找不到 savepoint 名 → `SAVEPOINT_DOES_NOT_EXIST`

### 8.3 答辩 Q&A 标准答案

**Q：BEGIN 时 snapshot 怎么设计？**  
A：在事务开始时，将整个数据库目录（meta + 各表 data 文件）复制到临时路径。这是逻辑一致的还原点；代价是磁盘拷贝，适合教学规模的小库。

**Q：COMMIT 后物理和逻辑结构发生什么？**  
A：逻辑上事务结束，未提交的临时状态被确认为永久状态。物理上先 FlushAllPages 把脏页写盘，然后删除 snapshot 目录，释放 savepoint，inTransaction 置 false。

**Q：savepoint 和 rollback 怎么设计？**  
A：每个 savepoint 对应一次目录 snapshot。ROLLBACK TO 用对应 snapshot 覆盖当前库并清 BufferPool；ROLLBACK（无 savepoint）回到 BEGIN 时的 snapshot；RELEASE 删除某个 savepoint 的 snapshot 但保持事务继续。

### 8.4 演示 SQL

```sql
BEGIN;
INSERT INTO t (id, name, age, gpa) VALUES (99, 'txn', 22, 3.99);
SELECT t.id, t.name FROM t WHERE t.id = 99;   -- 可见
COMMIT;
SELECT t.id, t.name FROM t WHERE t.id = 99;   -- 仍在

BEGIN;
INSERT INTO t (id, name, age, gpa) VALUES (100, 'rollback_me', 23, 2.0);
ROLLBACK;
SELECT t.id, t.name FROM t WHERE t.id = 100;  -- 空
```

### 8.5 测试命令

```bash
mvn test -Dtest=TransactionManagerTest
```

---

## 9. Task 5：演示（10 分）

### 9.1 作业要求

1. 完整命令行界面（输入命令 + 显示结果）
2. 尽量完善的异常处理
3. 清晰有效的课堂表达
4. 在规定时间内完成
5. 团队成员准时、不拖延

### 9.2 我们实现了什么

| 要求 | 实现 |
|------|------|
| CLI | `DBEntry.java`：JLine 读入，`CS307-DB>` 提示符 |
| 结果展示 | 表格式输出（列名居中、分隔线） |
| 异常处理 | `DBException` + `ExceptionTypes`；CLI 捕获后继续 |
| 批量演示 | `DemoRunner.java` + `demo/presentation.sql` |
| 文档 | `demo/PRESENTATION.md`、本文档 |

### 9.3 异常机制

- 统一异常：`DBException`，内含 `ExceptionTypes` 枚举
- 典型类型：`TABLE_ALREADY_EXIST`、`TABLE_DOES_NOT_EXIST`、`INVALID_SQL`、`TRANSACTION_REQUIRED` 等
- CLI 行为：打印 message + stack trace（可答辩时说生产环境应简化日志），**不退出主循环**

### 9.4 演示 checklist

- [ ] `./demo/run_demo.sh` 35 条全过
- [ ] 能现场 `EXPLAIN` 并解释三层算子
- [ ] 能演示 JOIN、索引、事务 rollback
- [ ] 说明 35 行测试数据
- [ ] 每人分工明确，控制 6–8 分钟

---

## 10. 实现完成度与已知缺口

### 10.1 完成度总表

| Task | 预估完成度 | 说明 |
|------|------------|------|
| Task 1 | ✅ 100% | LRU + Clock 测试通过 |
| Task 2 基础 | ✅ ~95% | DELETE 未实现；类型名与作业措辞略有差异 |
| Task 2 进阶 | ✅ ~90% | 优化器目前主要为 IndexScan 规则 |
| Task 3 | ✅ ~85% | B+ 树等值为主；范围扫描接口为空实现 |
| Task 4 | ✅ 100% | TransactionManagerTest 通过 |
| Task 5 | ✅ ~90% | CLI + demo 完整；表达依赖现场发挥 |

### 10.2 已知缺口（答辩诚实说明）

| 缺口 | 影响 | 建议说法 |
|------|------|----------|
| **DELETE SQL** | 作业 1.2 提到 | 「存储层有 DeleteRecord，SQL 层尚未接入 LogicalPlanner」 |
| **类型名 int/char/float** | 与 INT/VARCHAR/DOUBLE 措辞不同 | 「框架约定，语义等价」 |
| **B+ 树范围查询** | LessThan/MoreThan/Range 返回空迭代器 | 「作业重点在等值与 IndexScan 优化」 |
| **单表单列索引优化** | 仅 `col = const` | 「复合条件、覆盖索引未做」 |
| **框架自带测试失败** | ValueComparerTest 等 4 个 | 「原框架历史问题，与本次 Task 无关」 |

### 10.3 未提交变更提醒

- `pom.xml` 默认 mainClass 已改为 `DBEntry`（可能尚未 commit）
- 队友 pull 后应用 `mvn exec:java` 进 CLI，`run_demo.sh` 跑演示

---

## 11. 答辩 Q&A 题库（按 Task 分类）

### Task 1

1. **BufferPool 的作用？** → 页缓存，减少磁盘 I/O。
2. **pin/unpin？** → 引用计数；pin 中不可淘汰。
3. **LRU Victim 选谁？** → unpinned 中最久未使用者（链表头）。
4. **dirty 页淘汰前？** → 必须先 FlushPage。
5. **Clock 与 LRU？** → Clock 用环形队列+引用位近似 LRU。

### Task 2 基础

1. **SQL 执行主流程？** → 解析 → 逻辑计划 → 物理计划 → Volcano 迭代 → 存储。
2. **逻辑计划 vs 物理计划？** → 做什么 vs 怎么做。
3. **Filter 和 SeqScan 谁先执行完？** → 都不「全部执行完」；流水线逐行拉取。
4. **没有 WHERE 时有 Filter 吗？** → 没有。
5. **SeqScan 怎么遍历？** → page → slot(bitmap) → Record → TableTuple。
6. **offset/len？** → 列在定长 record 中的字节位置与长度。
7. **TableTuple 是什么？** → Record + 表 meta，提供按列名 getValue。
8. **COUNT 怎么实现？** → AggregateOperator 物化扫描+分组统计。

### Task 2 进阶

1. **NLJ 复杂度？** → O(n×m)。
2. **JOIN ON 在哪执行？** → NestedLoopJoin 产生候选，Filter 应用 ON。
3. **GROUP BY 实现？** → HashMap 按分组键聚合。
4. **ORDER BY 在哪？** → 通常在 Aggregate 之后 Sort。
5. **EXISTS 相关子查询？** → CorrelatedTuple 合并内外层列。
6. **ALTER DROP COLUMN 索引？** → 自动删除该列索引。

### Task 3

1. **索引存什么？** → 键（列值）→ RID。
2. **IndexScan vs SeqScan？** → 索引直达一行 vs 全表扫描。
3. **何时走 IndexScan？** → `列=常量` 且该列有索引。
4. **INSERT 与索引？** → IndexManager 同步 insert 到 B+ 树。

### Task 4

1. **snapshot 实现？** → BEGIN 时拷贝 CS307-DB 目录。
2. **ROLLBACK 为何要 clear BufferPool？** → 避免内存脏页与恢复后磁盘不一致。
3. **savepoint 栈？** → 每个 savepoint 一个 snapshot；ROLLBACK TO 恢复并弹出更晚的 savepoint。

### 综合

1. **BufferPool 是 SeqScan 的吗？** → 否，全库共享存储层。
2. **数据存在哪？** → CS307-DB/meta + 表/data。
3. **重启后数据还在吗？** → 在，持久化到磁盘。

---

## 12. 建议演示流程（6–8 分钟）

| 步骤 | 时长 | 内容 | SQL / 命令 |
|------|------|------|------------|
| 1 | 30s | 介绍架构 | 口头：SQL → Planner → 算子 → 存储 |
| 2 | 30s | DDL | `SHOW TABLES;` `DESCRIBE t;` |
| 3 | 1min | 基础查询 | `SELECT t.id, t.name FROM t WHERE t.age > 18;` |
| 4 | 30s | EXPLAIN | `EXPLAIN SELECT ...` 讲三层算子 |
| 5 | 1min | 聚合排序 | `SELECT t.age, max(t.gpa) FROM t GROUP BY t.age ORDER BY t.age;` |
| 6 | 1min | JOIN | `t JOIN dept ON t.id = dept.did` |
| 7 | 1min | 索引 | `CREATE INDEX` → `WHERE t.id = 5` → 对比 EXPLAIN |
| 8 | 1min | 事务 | BEGIN → INSERT → ROLLBACK |
| 9 | 30s | 收尾 | `./demo/run_demo.sh` 可一键复现 |

**或直接**： `./demo/run_demo.sh` 全程播放，主讲人同步解说关键点。

---

## 13. 团队分工建议

| 成员 | 负责 Task | 必会内容 |
|------|-----------|----------|
| A | Task 1 + Task 3 | BufferPool、LRU、B+树、IndexScanOptimizer |
| B | Task 2 基础 | SQL 流程、SeqScan、Filter、Project、EXPLAIN |
| C | Task 2 进阶 | JOIN、聚合、IN/EXISTS、ALTER |
| D | Task 4 + Task 5 | 事务 snapshot、demo 流程、异常处理 |

**会前 30 分钟**：一起跑 `./demo/run_demo.sh` + 过一遍本文档第 11 节题库。

---

## 14. 测试与验收命令

### 14.1 推荐测试套件（功能相关）

```bash
cd engine-project

mvn test -Dtest=\
LRUReplacerTest,\
ClockReplacerTest,\
NestedLoopJoinTest,\
AggregateOrderByTest,\
AdvancedFeaturesTest,\
IndexTest,\
TransactionManagerTest,\
PresentationDemoTest
```

### 14.2 演示冒烟

```bash
./demo/run_demo.sh
```

### 14.3 交互 CLI 冒烟

```bash
printf 'show tables;\nexit\n' | mvn -q compile exec:java
```

---

## 15. 术语表

| 术语 | 解释 |
|------|------|
| **Page** | 磁盘/内存中 4KB 的数据块 |
| **Frame** | BufferPool 中存放一页的槽位 |
| **RID** | Record ID = (pageNum, slotNum) |
| **Slot** | 页内固定大小的记录槽 |
| **Bitmap** | 标记 slot 是否存有有效记录 |
| **Tuple** | 算子间传递的一行数据抽象 |
| **TableTuple** | 表行 Tuple，含 Record + schema |
| **offset / len** | 列在 record 字节中的起始位置与长度 |
| **Volcano** | 迭代器模型：hasNext/Next/Current |
| **Logical Plan** | 逻辑算子树（EXPLAIN 输出） |
| **Physical Plan** | 物理算子实现 |
| **Snapshot** | 事务开始时数据库目录的拷贝 |
| **dirty page** | 内存中被修改、尚未写盘的页 |
| **pin / unpin** | 页的引用计数与可淘汰状态 |

---

## 16. 附录：一条 SQL 的完整执行路径

以如下 SQL 为例：

```sql
SELECT t.id, t.name FROM t WHERE t.id = 5;
```

（假设已存在 `CREATE INDEX idx_t_id ON t(id)`）

### 步骤 1：DBEntry 接收 SQL

`LogicalPlanner.resolveAndPlan(dbManager, sql)`

### 步骤 2：JSQLParser 解析为 Select AST

### 步骤 3：LogicalPlanner.handleSelect 构建计划

初始：

```
Project(id, name)
  └── Filter(id = 5)
        └── TableScan(t)
```

### 步骤 4：IndexScanOptimizer

识别 `id = 5` 且存在 `idx_t_id` → 替换为：

```
Project(id, name)
  └── IndexScan(t, idx_t_id, id, 5)
```

### 步骤 5：PhysicalPlanner

```
ProjectOperator
  └── BPlusTreeIndexScanOperator
```

### 步骤 6：执行

1. `ProjectOperator.Begin()` → child.Begin()
2. `BPlusTreeIndexScanOperator.Begin()`：
   - `index.EqualTo(5)` → RID
   - `GetRecord(RID)` → BufferPool.FetchPage → TableTuple
3. DBEntry 循环 `hasNext/Next/Current` 打印 `5 | ef`
4. `Close()`；`FlushAllPages`

### 步骤 7：若无索引

则保持 Filter + SeqScan，Filter 对每一行 `getValue("id")` 与 5 比较。

---

## 附：快速命令卡片（可打印）

```
┌──────────────────────────────────────────────────────────┐
│  CLI:      cd engine-project && mvn -q compile exec:java │
│  Demo:     cd engine-project && ./demo/run_demo.sh       │
│  Tests:    mvn test -Dtest=TransactionManagerTest,...    │
│  数据目录:  engine-project/CS307-DB/                      │
│  演示脚本:  engine-project/demo/presentation.sql (35条)  │
└──────────────────────────────────────────────────────────┘
```

---

**祝答辩顺利。**
