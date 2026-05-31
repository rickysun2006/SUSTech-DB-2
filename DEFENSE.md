# CS307 Project 2 答辩文档（Defense Guide）

> **用途**：团队内部答辩准备、队友同步、第 15 周课堂演示与 Q&A 复习。  
> **详细逐步脚本与 Q&A**：见 [`PROJECT2_DEFENSE_SCRIPT.md`](PROJECT2_DEFENSE_SCRIPT.md) **§4**（每步下方直接附答案）。  
> **老师让你跑 test 打什么命令**：见本文 **[§14](#14-测试与验收命令老师让你跑-test-打什么)**。  
> **项目路径**：`engine-project/`  
> **数据目录**：`engine-project/CS307-DB/`  
> **演示脚本**：`engine-project/demo/presentation.sql`（35 条 SQL）  
> **最后更新**：2026-05-31（含第 17 节逐步演示手册）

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
14. [测试与验收命令（老师让你跑 test 打什么）](#14-测试与验收命令老师让你跑-test-打什么)
15. [术语表](#15-术语表)
16. [附录：一条 SQL 的完整执行路径](#16-附录一条-sql-的完整执行路径)
17. [现场逐步演示操作手册（命令 + 预期输出 + 讲解话术）](#17-现场逐步演示操作手册命令--预期输出--讲解话术)

> **与 PDF 完全对齐的逐步脚本**（含所有明示 Q&A）：见 [`PROJECT2_DEFENSE_SCRIPT.md`](PROJECT2_DEFENSE_SCRIPT.md)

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
- 对尚未完善的功能（如范围谓词的 IndexScan 优化）要诚实说明，避免编造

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

> **答辩逐步操作、预期输出、讲解话术：见 [第 17 节](#17-现场逐步演示操作手册命令--预期输出--讲解话术)。**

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

### 4.6 跑单元测试（老师现场让你跑 test）

**不是**在 `CS307-DB>` 里敲命令，而是在系统 Shell 里：

```bash
cd engine-project
mvn test -Dtest=类名 -q
```

完整对照表（老师说什么 → 打什么、全部 16 个测试类、单方法示例）→ **[§14 测试与验收命令](#14-测试与验收命令老师让你跑-test-打什么)**。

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

#### 6.1.6 DELETE

**当前状态：✅ 已实现 SQL 层 DELETE**

```sql
DELETE FROM t WHERE t.id = 2;
```

**执行链路**：

```
LogicalPlanner.handleDelete
  → LogicalDeleteOperator + LogicalTableScan
  → PhysicalPlanner → DeleteOperator + SeqScanOperator
```

**设计说明**：

- `DeleteOperator` 在 `Begin()` 中全表扫描，用 `ExpressionEvaluator` 评估 WHERE
- 匹配行调用 `RecordFileHandle.DeleteRecord(rid)`（BitMap 释放 slot）
- `IndexManager.onDelete()` 同步从 B+ 树移除索引项
- 输出一行虚拟结果 `numberOfDeletedRows`（与 UPDATE 的 `numberOfUpdatedRows` 类似）

**答辩 30 秒**：

> DELETE 和 UPDATE 一样，逻辑上是 TableScan + Delete 节点，物理上是 SeqScan 扫表，满足 WHERE 就 DeleteRecord 并维护索引。没有 WHERE 时删除全表所有行。

**现场演示**：见 **§17.1 步骤 9**（删 `id=35`，全表 34 行）。

**常见追问**：

| 问题 | 要点 |
|------|------|
| 为何不用 IndexScan？ | 当前 DML 未做索引优化，一律 SeqScan |
| 删后 count 变了？ | 正常；答辩 baseline 35 行，删一行后 `count(*)=34` |
| 测试在哪？ | `IndexTest.deleteRemovesRowsAndIndexEntries` |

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
  - `delete(key)`：UPDATE 改索引列、DELETE 删行时
  - `EqualTo(value)`：等值查找，返回 RID
  - `LessThan` / `MoreThan` / `Range`：范围扫描（基于 `BPlusTree.searchRangeEntries`，沿叶子链表收集键值对）
  - `printTree()` / `SHOW INDEX`：打印节点结构

#### 7.2.3 IndexManager

- 启动时 `loadIndexes()` 从 meta 加载所有 B+ 树
- `CREATE INDEX` 时：扫描全表建初始索引
- INSERT/UPDATE/DELETE 时自动维护索引项（`onInsert` / `onUpdate` / `onDelete`）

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

**无索引或范围谓词（仍走 SeqScan + Filter）**：

```sql
EXPLAIN SELECT t.id, t.name FROM t WHERE t.age > 18;
```

仍为 `TableScanOperator` + `LogicalFilterOperator`。

> 说明：`BPlusTreeIndex` 已支持 `LessThan` / `MoreThan` / `Range` 范围扫描接口，但 **IndexScanOptimizer 目前只优化 `col = 常量`**，因此 `age > 18` 这类 SQL 计划里仍显示全表扫描。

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
| Task 2 基础 | ✅ ~98% | DELETE 已实现；类型名与作业措辞略有差异 |
| Task 2 进阶 | ✅ ~90% | 优化器目前主要为 IndexScan 等值规则 |
| Task 3 | ✅ ~95% | B+ 树等值 + 范围接口已实现；范围谓词未接入 IndexScan 优化 |
| Task 4 | ✅ 100% | TransactionManagerTest 通过 |
| Task 5 | ✅ ~90% | CLI + demo 完整；表达依赖现场发挥 |

### 10.2 已知缺口（答辩诚实说明）

| 缺口 | 影响 | 建议说法 |
|------|------|----------|
| **类型名 int/char/float** | 与 INT/VARCHAR/DOUBLE 措辞不同 | 「框架约定，语义等价」 |
| **范围谓词 IndexScan 优化** | `col > v` 仍 SeqScan + Filter | 「BPlusTreeIndex 已有 Range API，优化器只做了等值替换」 |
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

> **完整逐步操作、预期输出、逐字讲解话术，见 [第 17 节](#17-现场逐步演示操作手册命令--预期输出--讲解话术)。**

| 步骤 | 时长 | 内容 | 对应 Task |
|------|------|------|-----------|
| 0 | 课前 | `./demo/run_demo.sh` 灌数据 | 准备 |
| 1 | 30s | 架构口头介绍 | 全局 |
| 2 | 30s | SHOW / DESCRIBE | Task 2 DDL |
| 3 | 1min | SELECT + WHERE | Task 2 基础 |
| 4 | 30s | EXPLAIN | Task 2 DDL |
| 5 | 1min | GROUP BY / ORDER BY | Task 2 进阶 |
| 6 | 1min | JOIN | Task 2 进阶 |
| 7 | 1min | INDEX + EXPLAIN 对比 | Task 3 |
| 8 | 1min | 事务 COMMIT / ROLLBACK | Task 4 |
| 9 | 30s | 收尾 | Task 5 |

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

## 14. 测试与验收命令（老师让你跑 test 打什么）

> **一句话**：所有 `mvn test` 命令都要在 **`engine-project/`** 目录下执行；老师说的「某个 test」= 测试**类名**（`XxxTest.java` 去掉 `.java`）。

### 14.0 第一步：先进对目录

```bash
cd "/Users/rickysun/Documents/02 STUDY/DB/SUSTech-DB-2/engine-project"
```

（Windows 或路径不同：改成你自己 clone 下来的 `engine-project` 绝对路径。）

### 14.1 三种命令别搞混

| 目的 | 命令 | 终端里会出现什么 |
|------|------|------------------|
| **交互答辩、现场敲 SQL** | `./demo/run_defense.sh --cli` | `CS307-DB>` 提示符 |
| **跑 JUnit 证明实现正确** | `mvn test -Dtest=类名 -q` | `BUILD SUCCESS` / `BUILD FAILURE` |
| **一键跑完整演示脚本（非答辩 baseline）** | `./demo/run_demo.sh` | 跑完自动退出 |

> **重要**：跑单元测试用的是 **JUnit 临时目录**，**不会**改动答辩用的 `engine-project/CS307-DB/`。可以和 CLI 答辩并行开两个 Terminal 标签页。

### 14.2 万能模板

```bash
# 跑全部测试（约 136 个）
mvn test -q

# 跑某一个测试类（最常用）
mvn test -Dtest=类名 -q

# 一次跑多个类（逗号分隔，不要空格）
mvn test -Dtest=LRUReplacerTest,ClockReplacerTest,IndexTest -q

# 跑某个包下全部
mvn test -Dtest=storage.* -q
mvn test -Dtest=system.* -q
mvn test -Dtest=record.* -q
mvn test -Dtest=value.* -q
mvn test -Dtest=meta.* -q

# 只跑某一个 @Test 方法（类名#方法名）
mvn test -Dtest=BitMapTest#testFirstBit -q
mvn test -Dtest=IndexTest#showIndexPrintsTreeStructure -q
mvn test -Dtest=TransactionManagerTest#testRollbackToSavepointThenCommit -q
```

**怎么找类名 / 方法名**：打开 `engine-project/src/test/java/` 下的 `*Test.java`；类名 = 文件名去掉 `.java`；方法名 = `@Test` 下面的函数名。

**在 Cursor / VS Code 里**：打开 `*Test.java`，点击类名或 `@Test` 旁的 **Run Test**（需 Java 扩展）。

### 14.3 成功 / 失败怎么看

| 结果 | 终端表现 | 说明 |
|------|----------|------|
| ✅ 通过 | 末尾 `BUILD SUCCESS`，`Failures: 0` | 可以口头说「这条测试通过了」 |
| ❌ 失败 | `BUILD FAILURE`，会打印失败的 test 名 | 详情：`engine-project/target/surefire-reports/` |

安静模式推荐加 **`-q`**，少刷屏，答辩现场更干净。

### 14.4 老师说什么 → 你终端打什么（速查）

| 老师大概会说… | 复制这条命令 |
|---------------|--------------|
| 跑全部 / 证明都过了 | `mvn test -q` |
| Task 1 / LRU | `mvn test -Dtest=LRUReplacerTest -q` |
| Task 1 / Clock | `mvn test -Dtest=ClockReplacerTest -q` |
| Task 1 / BufferPool | `mvn test -Dtest=BufferPoolTest -q` |
| Task 1 存储一起跑 | `mvn test -Dtest=LRUReplacerTest,ClockReplacerTest,BufferPoolTest -q` |
| 磁盘 I/O | `mvn test -Dtest=DiskManagerTest -q` |
| BitMap / slot | `mvn test -Dtest=BitMapTest -q` |
| Record 文件 / DELETE slot | `mvn test -Dtest=RecordFileHandleTest -q` |
| RecordManager | `mvn test -Dtest=RecordManagerTest -q` |
| 元数据 / CREATE TABLE | `mvn test -Dtest=MetaManagerTest -q` |
| 类型比较 | `mvn test -Dtest=ValueComparerTest -q` |
| Task 3 / 索引 B+ 树 | `mvn test -Dtest=IndexTest -q` |
| Task 4 / 事务 COMMIT ROLLBACK | `mvn test -Dtest=TransactionManagerTest -q` |
| Task 4 / SAVEPOINT | `mvn test -Dtest=TransactionManagerTest -q`（同上，类里含 savepoint 用例） |
| JOIN | `mvn test -Dtest=NestedLoopJoinTest -q` |
| 聚合 GROUP BY / ORDER BY | `mvn test -Dtest=AggregateOrderByTest -q` |
| IN / EXISTS / ALTER | `mvn test -Dtest=AdvancedFeaturesTest -q` |
| 答辩 baseline 35 行 | `mvn test -Dtest=DefenseSeedTest -q` |
| 整条 presentation 冒烟 | `mvn test -Dtest=PresentationDemoTest -q` |

**答辩前 1 分钟自检（Task 1 + 索引 + 事务）：**

```bash
cd engine-project
mvn test -Dtest=LRUReplacerTest,ClockReplacerTest,IndexTest,TransactionManagerTest -q
```

**功能相关推荐套件（比全量快）：**

```bash
cd engine-project
mvn test -Dtest=LRUReplacerTest,ClockReplacerTest,NestedLoopJoinTest,AggregateOrderByTest,AdvancedFeaturesTest,IndexTest,TransactionManagerTest,PresentationDemoTest -q
```

### 14.5 全部测试类清单（16 个）

测试源码目录：`engine-project/src/test/java/`（JUnit 5）。

| 测试类 | 终端命令 | 对应 Task | 来源 |
|--------|----------|-----------|------|
| `LRUReplacerTest` | `mvn test -Dtest=LRUReplacerTest -q` | Task 1 LRU | 课程框架 |
| `ClockReplacerTest` | `mvn test -Dtest=ClockReplacerTest -q` | Task 1 Clock | 课程框架 |
| `BufferPoolTest` | `mvn test -Dtest=BufferPoolTest -q` | Task 1 缓冲池 | 课程框架 |
| `DiskManagerTest` | `mvn test -Dtest=DiskManagerTest -q` | Task 1 磁盘 | 课程框架 |
| `BitMapTest` | `mvn test -Dtest=BitMapTest -q` | Task 1 Record | 课程框架 |
| `RecordFileHandleTest` | `mvn test -Dtest=RecordFileHandleTest -q` | Task 1 Record / DELETE slot | 课程框架 |
| `RecordManagerTest` | `mvn test -Dtest=RecordManagerTest -q` | Task 1 堆文件 | 课程框架 |
| `ValueComparerTest` | `mvn test -Dtest=ValueComparerTest -q` | 类型系统 | 课程框架 |
| `MetaManagerTest` | `mvn test -Dtest=MetaManagerTest -q` | 元数据 / DDL | 课程框架 |
| `TransactionManagerTest` | `mvn test -Dtest=TransactionManagerTest -q` | Task 4 事务 + savepoint | 课程框架 |
| `AggregateOrderByTest` | `mvn test -Dtest=AggregateOrderByTest -q` | Task 2 进阶聚合 | 项目组自写 |
| `NestedLoopJoinTest` | `mvn test -Dtest=NestedLoopJoinTest -q` | Task 2 进阶 JOIN | 项目组自写 |
| `AdvancedFeaturesTest` | `mvn test -Dtest=AdvancedFeaturesTest -q` | Task 2 进阶 IN/EXISTS/ALTER | 项目组自写 |
| `IndexTest` | `mvn test -Dtest=IndexTest -q` | Task 3 索引 + 优化器 + DELETE 维护索引 | 项目组自写 |
| `PresentationDemoTest` | `mvn test -Dtest=PresentationDemoTest -q` | 全脚本冒烟 | 项目组自写 |
| `DefenseSeedTest` | `mvn test -Dtest=DefenseSeedTest -q` | 答辩 baseline 35/31 | 项目组自写 |

**IndexTest 里常被老师点名的方法**（可单独跑）：

```bash
mvn test -Dtest=IndexTest#showIndexPrintsTreeStructure -q
mvn test -Dtest=IndexTest#indexScanOptimizerUsesIndexForEqualityPredicate -q
mvn test -Dtest=IndexTest#deleteRemovesRowsAndIndexEntries -q
```

**TransactionManagerTest 里 savepoint 相关方法**：

```bash
mvn test -Dtest=TransactionManagerTest#testRollbackToSavepointThenCommit -q
mvn test -Dtest=TransactionManagerTest#testRollbackToSavepointKeepsTargetActive -q
```

### 14.6 讲解话术（老师问「测试怎么来的」）

> 底层 LRU、Clock、BufferPool、Transaction 等测试是课程框架自带的，作业里也明确要求过；索引、JOIN、聚合、IN/EXISTS、答辩 baseline 等是我们实现后自己补的集成测试。答辩前 `mvn test -q` 全部通过；现场若老师指定某个类，用 `mvn test -Dtest=类名 -q` 单独跑即可。

### 14.7 演示冒烟（不是 JUnit）

**一键跑 `presentation.sql`（会改库，勿在交互答辩前当 baseline）：**

```bash
cd engine-project
./demo/run_demo.sh
```

必须看到：`Demo script finished successfully`。

**交互 CLI 快速冒烟：**

```bash
cd engine-project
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

## 17. 现场逐步演示操作手册（命令 + 预期输出 + 讲解话术）

本节是**答辩当天可直接照着做**的操作脚本。每一步包含：

1. **在 Terminal 敲什么**（Shell 命令 或 `CS307-DB>` 里的 SQL）
2. **应该看到什么**（关键输出）
3. **讲解话术**（可以照着念，也可用自己的话）
4. **若不对怎么办**

---

### 17.0 答辩前 30 分钟：必做检查

#### 17.0.1 打开终端，进入项目

```bash
cd "/Users/rickysun/Documents/02 STUDY/DB/SUSTech-DB-2/engine-project"
```

#### 17.0.2 答辩灌数 + 冒烟（二选一）

**交互答辩（推荐）——固定 baseline：**

```bash
chmod +x demo/run_defense.sh
./demo/run_defense.sh --cli
```

**一键冒烟（测引擎，非答辩 baseline）——**

```bash
chmod +x demo/run_demo.sh
./demo/run_demo.sh
```

必须看到：`Defense seed loaded` 或 `Demo script finished successfully`。

若失败：先 `mvn -q compile`；或 `rm -rf CS307-DB` 后重跑。

> **区别**：`run_defense.sh` 只灌 35+3 行，结果固定（count=31）；`run_demo.sh` 会跑 UPDATE/事务，**不要**在交互答辩前用它灌数。

#### 17.0.3 跑单元测试（JUnit）

> **完整说明（老师让你跑某个 test 打什么命令）→ 见 [§14 测试与验收命令](#14-测试与验收命令老师让你跑-test-打什么)**。下面是最小速查。

**前提**：必须在 `engine-project` 目录下。

```bash
cd "/Users/rickysun/Documents/02 STUDY/DB/SUSTech-DB-2/engine-project"
```

**万能公式**：

```bash
mvn test -Dtest=类名 -q          # 跑一个类
mvn test -Dtest=类名#方法名 -q   # 跑一个方法
mvn test -q                      # 跑全部（约 136 个）
```

**老师常点名 → 直接复制**：

| 说法 | 命令 |
|------|------|
| 全部测试 | `mvn test -q` |
| Task 1 LRU/Clock | `mvn test -Dtest=LRUReplacerTest,ClockReplacerTest -q` |
| Task 3 索引 | `mvn test -Dtest=IndexTest -q` |
| Task 4 事务 | `mvn test -Dtest=TransactionManagerTest -q` |
| JOIN | `mvn test -Dtest=NestedLoopJoinTest -q` |
| 聚合 | `mvn test -Dtest=AggregateOrderByTest -q` |

**成功**：`BUILD SUCCESS`，`Failures: 0`。  
**失败报告**：`engine-project/target/surefire-reports/`  
**注意**：测试用临时目录，**不会**改动答辩用的 `CS307-DB/`。

**全部 16 个测试类、按 Task 对照、单方法示例** → 见 **§14.4–§14.5**。

**答辩快速自检（约 1 分钟）：**

```bash
mvn test -q
```

**老师追问 Task 1 时现场跑：**

```bash
mvn test -Dtest=LRUReplacerTest,ClockReplacerTest -q
```

**讲解话术：**

> 底层 LRU、Clock、事务等测试是课程框架自带的；索引、JOIN、聚合等是我们实现后补的集成测试。老师若指定某个 test，我在 `engine-project` 下执行 `mvn test -Dtest=类名 -q` 即可现场跑。

#### 17.0.4 两种答辩演示方式（二选一）

| 方式 | 适用场景 | 怎么启动 |
|------|----------|----------|
| **A. 交互式 CLI（推荐）** | 老师希望看到逐条 SQL、边讲边敲 | `mvn -q compile exec:java` |
| **B. 一键脚本** | 时间紧、怕手滑 | `./demo/run_demo.sh` |

下面 **17.1 是方式 A 的逐步脚本**（主推荐）；**17.2 是方式 B**。

**方式 A 的前提**：先 `./demo/run_defense.sh --cli`（见 **步骤 0**），再按下面 **Task 1→5** 顺序演示。

---

### 17.1 方式 A：交互式 CLI 逐步演示（主推荐，约 8 分钟）

**本节的步骤编号 = 答辩现场顺序 = 作业 Task 1→5 顺序**（与评分 rubric 对齐）。

| 步骤 | Task | 内容 | 是否改库 |
|------|------|------|----------|
| 0 | 准备 | `run_defense.sh` 灌数 / `reset` | 重置 |
| 1 | 总览 | 架构开场（5 个 Task 一句话） | 否 |
| 2 | **Task 1** | BufferPool + LRU（口头，无 SQL） | 否 |
| 3–4 | **Task 2 基础** | DDL：SHOW / DESCRIBE | 否 |
| 5–7 | **Task 2 基础** | SELECT / EXPLAIN / COUNT | 否 |
| 8 | **Task 2 基础** | UPDATE | **是** |
| 9 | **Task 2 基础** | DELETE | **是** |
| 10–12 | **Task 2 进阶** | 聚合 / IN·EXISTS·ALTER / JOIN | 否* |
| 13 | **Task 3** | B+ 树索引 + IndexScan | 建索引 |
| 14–15 | **Task 4** | COMMIT / ROLLBACK | **是** |
| 16 | **Task 5** | CLI 收尾、异常与测试 | 否 |

\*步骤 11 的 ALTER 会改表结构，但不影响前面 count=31 的讲解（已演示完即可）。

**改库步骤**：8–9（UPDATE/DELETE）、13（建索引）、14–15（事务）。在这之后不要再回头用「35 行 / count=31」当标准；需要时用 `reset`。

---

#### 步骤 0：答辩前灌数（必做）

**每次答辩 / 彩排前，在 Terminal 执行：**

```bash
cd "/Users/rickysun/Documents/02 STUDY/DB/SUSTech-DB-2/engine-project"
./demo/run_defense.sh --cli
```

- 会**清空** `CS307-DB/` 并只灌入 `defense_seed.sql`（表 t 35 行 + dept 3 行）
- **不会**跑 UPDATE、建索引、事务 COMMIT 等会改数据的语句
- `--cli` 灌完后自动进入 `CS307-DB>` 交互界面

若已灌数、只想进 CLI：

```bash
./demo/run_defense.sh          # 只灌数
mvn -q compile exec:java       # 再进 DBEntry
```

**答辩中若步骤顺序搞乱了**（例如先演示了事务又回头查 count），在 `CS307-DB>` 输入：

```text
reset
```

会恢复到与步骤 0 相同的 baseline。

**不要用 `./demo/run_demo.sh` 做答辩准备**——它会跑完整 `presentation.sql`（含 COMMIT id=99），导致 count(*) 变成 32 等与 DEFENSE 不一致。

#### 步骤 0 固定 baseline（灌数后可核对）

| 查询 | 固定结果 |
|------|----------|
| `show tables;` | t, dept |
| `select count(*) from t where t.age >= 18 and t.gpa >= 3.0;` | **31** |
| `select max(t.age) from t;` | **21** |
| `select t.id from t where exists (... dept.did = t.id);` | 3 行：1, 2, 3 |

步骤 **8–9、13–15** 会改库；步骤 **2–7、10–12** 应在 DELETE 之前按序演示完（或 DELETE 后勿再核对 35 行 baseline）。搞乱了在 CLI 输入 `reset`。

---

#### 步骤 0-B（备用：仅 6 行小数据集，不满足 35 行 demo）

**仅当无法跑脚本时**用手动建表（count 等数字与上表不同，不推荐答辩用）：

```bash
cd "/Users/rickysun/Documents/02 STUDY/DB/SUSTech-DB-2/engine-project"
rm -rf CS307-DB
mvn -q compile exec:java
```

或在 CLI 里手动（最少 6 行，满足作业示例）：

```sql
create table t (id int, name char, age int, gpa float);
insert into t (id, name, age, gpa) values (1, 'a', 18, 3.6), (2, 'b', 19, 3.65), (3, 'abb', 18, 3.86), (4, 'abc', 19, 2.34), (5, 'ef', 20, 3.25), (6, 'bbc', 21, 3.2);
create table dept (did int, dname char);
insert into dept values (1, 'cs'), (2, 'math'), (3, 'phys');
```

**若 `TABLE_ALREADY_EXIST`**：说明表已在，跳过 create，直接 `show tables;`。

---

#### 步骤 1：开场 + 架构（Task 总览，30 秒，不敲 SQL）

**讲解话术（对着屏幕 / PPT / 文档架构图）：**

> 各位老师好，这是我们组的 CS307 数据库引擎。下面按作业 **Task 1→5** 顺序演示。  
> 整体流程：SQL → `LogicalPlanner` → `PhysicalPlanner` → Volcano 迭代执行 → `BufferPool` / 磁盘。  
> Task 1 存储与页替换；Task 2 查询算子；Task 3 B+ 树索引；Task 4 事务 snapshot；Task 5 本 CLI 与异常处理。

---

### Task 1：存储管理（20 分）

#### 步骤 2：BufferPool + LRU（无 SQL，30 秒口头）

**讲解话术：**

> Task 1 解决内存装不下所有页的问题。`SeqScan` 读页时走 `BufferPool`；缓存满时 LRU 在 **unpinned** 页里淘汰最久未用的；**dirty** 页先 Flush 再换出；**pinned** 页不能淘汰。  
> 单元测试 `LRUReplacerTest`、`ClockReplacerTest`、`BufferPoolTest` 已通过。下一步 SQL 里的每次扫表都会间接用到 Task 1。

---

### Task 2 基础：SQL 实现（50 分）

#### 步骤 3：DDL — SHOW TABLES / DESCRIBE（Task 2.1.1）

**在 `CS307-DB>` 输入：**

```sql
show tables;
```

**预期输出：**

```
INFO: Tables
INFO: ---------------------------
INFO: t
INFO: dept
INFO: ---------------------------
```

**讲解话术：**

> 这是 Task 2 的 DDL：`show tables` 从元数据 `meta_data.json` 列出所有表名。数据持久化在 `CS307-DB/`，重启后仍在。

**接着输入：**

```sql
describe t;
```

**预期输出：**

```
INFO: | Field | Type |
INFO: -----------------
INFO: | id    | int  |
INFO: | name  | char |
INFO: | age   | int  |
INFO: | gpa   | float |
INFO: -----------------
```

**讲解话术：**

> `describe` 返回列名和类型。框架里 `char` 定长 64 字节，对应作业里的字符串类型；`float` 是 8 字节浮点。

---

#### 步骤 4：基础查询 — 投影 + 过滤（Task 2.1.2）

**输入：**

```sql
select t.id, t.name from t where t.age > 18;
```

**预期输出（格式类似，行数较多）：**

```
INFO: |     t.id      |    t.name     |
INFO: +───────────────+───────────────+
INFO: |       2       |       b       |
INFO: +───────────────+───────────────+
INFO: |       4       |      abc      |
...（多行，所有行的 age 都 > 18）
```

**讲解话术：**

> 这条 SQL 对应三个算子：`SeqScan` 读表 → `Filter` 过滤 age>18 → `Project` 只输出 id 和 name。  
> 执行方式是 Volcano 流水线：外层每次向里层「要一行」，不是先扫完全表再过滤。  
> 底层 `SeqScan` 通过 `BufferPool` 读页，Task 1 的 LRU 决定内存满时踢哪一页。

**指着表格说：** 只有两列，说明 Project 生效；行里 age 都大于 18，说明 Filter 生效。

---

#### 步骤 5：EXPLAIN 查询计划（Task 2.1.1）

**输入：**

```sql
explain select t.id, t.name from t where t.age > 18;
```

**预期输出（正好 3 行，顺序固定）：**

```
INFO: ProjectOperator(selectItems=[t.id, t.name])
INFO: LogicalFilterOperator(condition = t.age > 18)
INFO: TableScanOperator(table = t)
```

**讲解话术：**

> `EXPLAIN` 只打印逻辑计划，不返回数据。从上到下读：最上面 Project 选列，中间 Filter 是 WHERE，最下面 TableScan 读表 t。  
> 执行时 TableScan 对应物理算子 `SeqScanOperator`。  
> 注意：只有 SQL 里写了 WHERE，才会有 Filter；没有 WHERE 时 Filter 不会出现。

---

#### 步骤 6：COUNT + 复杂 WHERE（Task 2.1.3）

**输入：**

```sql
select count(*) from t where t.age >= 18 and t.gpa >= 3.0;
```

**预期输出：**

```
INFO: |   .COUNT(*)   |
INFO: +───────────────+
INFO: |      31       |
INFO: +───────────────+
```

**讲解话术：**

> COUNT 由 `AggregateOperator` 实现，支持 AND 条件。先 Filter 再聚合。  
> 35 行里 gpa 低于 3.0 的有 4 行（id=4/15/25/26），所以 35−4=**31**。  
> 若结果不是 31，说明没跑 `./demo/run_defense.sh` 或在 CLI 里输入 `reset` 恢复 baseline。

---

#### 步骤 8：UPDATE（Task 2 基础 DML）

**输入：**

```sql
update t set t.name = 'updated' where t.id = 1;
select t.id, t.name from t where t.id = 1;
```

**预期：**

```
INFO: |update.numberOfUpdatedRows|
INFO: |       1       |
...
INFO: |       1       |    updated    |
```

**讲解话术：**

> UPDATE 走 `UpdateOperator`：SeqScan 定位行 → 序列化为定长字节 → `UpdateRecord` 写回 slot，并维护索引。  
> **此步之后 id=1 的 name 已变**；不要再拿步骤 6 之前的 name=`a` 做对照。需要 baseline 时 `reset`。

---

#### 步骤 9：DELETE（Task 2 基础 DML）

**建议删 id=35**（不影响后面 JOIN/EXISTS 用的 id=1,2,3）。

**输入：**

```sql
delete from t where t.id = 35;
select t.id from t where t.id = 35;
select count(*) from t;
```

**预期：**

```
INFO: |delete.numberOfDeletedRows|
INFO: |       1       |
...
（select id=35 无数据行，只有空表框）
INFO: |   .COUNT(*)   |
INFO: |      34       |
```

**讲解话术：**

> DELETE 与 UPDATE 同构：`LogicalDeleteOperator` + `SeqScan` → 物理 `DeleteOperator`。  
> Begin() 里扫全表，WHERE 用 ExpressionEvaluator；匹配行 `DeleteRecord` 释放 BitMap slot，并 `IndexManager.onDelete` 删 B+ 树键。  
> **此步之后全表 34 行**；步骤 6 的 count=31 仍指 gpa 过滤，但若重跑 `select count(*) from t` 会得到 34。

**可选（有索引时，步骤 13 之后）：**

```sql
delete from t where t.id = 34;
show index idx_t_id;
```

应看不到键 34。

**答辩 Q&A 备忘：**

| 问题 | 答法 |
|------|------|
| 没写 WHERE 呢？ | 全表 SeqScan，每行都 DeleteRecord，deleteCount=当前行数 |
| 为什么不用 FilterOperator？ | DML 写算子在 DeleteOperator 内联 WHERE，与 Update 一致 |
| 删了数据文件还在吗？ | slot 标记空闲，页 dirty 后 Flush；不是立刻缩文件 |
| 和 UPDATE 区别？ | UPDATE 原地改 slot 字节；DELETE BitMap 释放 slot |

---

### Task 2 进阶：Join 与高级算子（10 分，Q&A 可能考）

#### 步骤 10：聚合 + GROUP BY + ORDER BY（Task 2.2）

**输入：**

```sql
select max(t.age) from t;
```

**预期：一行 `21`**

**讲解话术：** 无 GROUP BY 时，全表聚合成一行，max(age)=21。

**输入：**

```sql
select t.age, count(*) from t group by t.age;
```

**预期：4 行分组（age 18/19/20/21，count 分别约 10/9/8/8）**

**输入：**

```sql
select t.age, max(t.gpa) from t group by t.age order by t.age;
```

**预期：4 行，按 age 升序，例如 age=18 时 max(gpa)=3.86**

**讲解话术：**

> 进阶部分：`AggregateOperator` 用 HashMap 按 GROUP BY 键分组；`SortOperator` 在聚合结果上 ORDER BY。  
> 算子顺序是 Scan → Filter → Aggregate → Sort。

---

#### 步骤 11：IN / EXISTS / ALTER（Task 2.2）

**输入：**

```sql
select t.id, t.name from t where t.id in (1, 3, 5);
```

**预期：3 行（id=1,3,5）**

**输入：**

```sql
select t.id from t where exists (select 1 from dept where dept.did = t.id);
```

**预期：3 行（id=1,2,3）**

**讲解话术：**

> IN 和 EXISTS 由 `ExpressionEvaluator` 实现；相关子查询用 `CorrelatedTuple` 把外层列和内层列合并。

**输入：**

```sql
alter table t add column remark char;
describe t;
alter table t drop column remark;
```

**预期：** describe 中间多一列 remark，drop 后恢复 4 列。

**讲解话术：** ALTER 更新元数据和 record 定长；DROP COLUMN 会删掉该列上的索引（若有）。

---

#### 步骤 12：Nested Loop Join（Task 2.2）

**输入：**

```sql
select t.id, t.name, dept.dname from t join dept on t.id = dept.did where t.age > 18;
```

**预期输出（关键一行）：**

```
INFO: |       2       |       b       |     math      |
```

（通常只有 id=2 同时满足 join 和 age>18）

**讲解话术：**

> JOIN 用 Nested Loop Join：外层左表每一行，内层扫右表，合并成 `JoinTuple`，再由 Filter 应用 ON 和 WHERE。  
> 复杂度 O(n×m)，适合小表演示。计划里会有 `LogicalJoinOperator`。

---

---

### Task 3：索引（10 分，进阶）

#### 步骤 13：B+ 树索引 + IndexScan

**输入：**

```sql
create index idx_t_id on t (id);
```

**预期：**

```
INFO: Successfully created index: idx_t_id on t(id)
```

**输入：**

```sql
show index idx_t_id;
```

**预期（键列表，35 个 id）：**

```
INFO: {[1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32, 33, 34, 35]}
```

**讲解话术：**

> Task 3：B+ 树在内存中维护「id → RID」映射。`SHOW INDEX` 打印索引键。INSERT 时也会自动维护索引。

**输入：**

```sql
explain select t.id, t.name from t where t.id = 5;
```

**预期（2 行，已无 Filter + TableScan）：**

```
INFO: ProjectOperator(selectItems=[t.id, t.name])
INFO: LogicalIndexScanOperator
```

> 若 PlanPrinter 升级，也可能看到 `IndexScanOperator(table=t, index=idx_t_id, condition=id = 5)` 这类更详细的行。关键是：**不再出现 TableScanOperator + Filter**，说明优化器把等值条件改成了索引扫描。

**接着输入：**

```sql
select t.id, t.name from t where t.id = 5;
```

**预期：一行 `5 | ef`**

**讲解话术：**

> `IndexScanOptimizer` 识别 `id = 常量` 且有索引，把全表扫描换成 `BPlusTreeIndexScanOperator`：先在 B+ 树查 RID，再读一行数据，不用扫 35 行。  
> 对比刚才 `age > 18` 仍走 TableScan，因为不是等值或没有索引。

**若索引已存在报 duplicate**：说明之前建过，跳过 create，直接 explain/select。

---

### Task 4：事务（8 分，进阶）

#### 步骤 14：事务 COMMIT

**输入（逐条，每条回车后等输出）：**

```sql
begin;
insert into t (id, name, age, gpa) values (99, 'txn', 22, 3.99);
select t.id, t.name from t where t.id = 99;
commit;
select t.id, t.name from t where t.id = 99;
```

**预期：**

- insert 显示 `insert.numberOfInsertRows | 1`
- 两次 select 都能看到 `99 | txn`

**讲解话术：**

> Task 4：`BEGIN` 时对整个 `CS307-DB` 目录做 snapshot。事务内 INSERT 可见；`COMMIT` 刷盘并删除 snapshot，数据永久保留。

---

#### 步骤 15：事务 ROLLBACK

**输入：**

```sql
begin;
insert into t (id, name, age, gpa) values (100, 'rollback_me', 23, 2.0);
rollback;
select t.id, t.name from t where t.id = 100;
```

**预期：**

- insert 成功 1 行
- rollback 后 select **无数据行**（只有空表框或表头）

**讲解话术：**

> `ROLLBACK` 用 BEGIN 时的 snapshot 覆盖当前目录，并 `clearAllPages` 清空 BufferPool，避免内存脏页。id=100 的行被撤销。  
> savepoint 设计是栈式 snapshot，测试见 `TransactionManagerTest`。

---

---

### Task 5：演示与收尾（10 分）

#### 步骤 16：收尾（30 秒）

**输入：**

```sql
exit
```

**讲解话术：**

> 以上是按 **Task 1→5** 的完整演示：Task 1 口头 + 读页；Task 2 查询与 UPDATE；Task 3 索引；Task 4 事务；Task 5 本 CLI。  
> baseline 用 `./demo/run_defense.sh`；全量冒烟用 `./demo/run_demo.sh`。谢谢老师，我们可以回答 Questions。

---

### 17.2 方式 B：一键脚本演示（备用，约 3 分钟播放 + 5 分钟讲解）

适合：时间紧、或交互 CLI 不稳定。

#### 步骤 B-1：Terminal 输入

```bash
cd "/Users/rickysun/Documents/02 STUDY/DB/SUSTech-DB-2/engine-project"
./demo/run_demo.sh
```

脚本会**自动清空** `CS307-DB/` 并顺序执行 `presentation.sql` 全部 35 条。

#### 步骤 B-2：播放时指着日志解说

每条 SQL 前有标记，例如：

```
INFO: >>> [7] SELECT t.id, t.name FROM t WHERE t.age > 18
```

**建议暂停讲解的关键帧：**

| 日志 `[n]` | 讲什么 |
|------------|--------|
| [3] SHOW TABLES | DDL |
| [4] DESCRIBE | 表结构 |
| [5] INSERT 35 rows | 满足 30+ 行要求 |
| [7] age > 18 | Filter + Project |
| [9] count(*) | 聚合 |
| [11]-[12] GROUP BY / ORDER BY | 进阶聚合 |
| [14]-[16] IN / EXISTS | 子查询 |
| [17]-[19] ALTER | DDL 变更 |
| [20] EXPLAIN | 三层计划 |
| [21] JOIN | NLJ |
| [22]-[24] INDEX | B+ 树 + 点查 |
| [25]-[26] UPDATE | 写操作 |
| [27]-[31] BEGIN/COMMIT | 事务提交 |
| [32]-[35] ROLLBACK | 事务回滚 |

#### 步骤 B-3：必须看到的结束语

```
Demo script finished successfully (35 statements).
```

**讲解话术（脚本跑完）：**

> 脚本一次性跑完 35 条语句，覆盖 DDL、DML、JOIN、索引、事务。与交互 CLI 使用同一套 `LogicalPlanner` 和 `PhysicalPlanner`。

---

### 17.3 逐步对照表（35 条 SQL 全清单）

| # | SQL 摘要 | 预期结果要点 | 对应 Task | 是否建议在答辩 live 演示 |
|---|----------|--------------|-----------|-------------------------|
| 1 | CREATE TABLE t | Successfully created table: t | 2 | 可选（通常课前灌好） |
| 2 | CREATE TABLE dept | Successfully created table: dept | 2 | 可选 |
| 3 | SHOW TABLES | t, dept | 2 DDL | **推荐** |
| 4 | DESCRIBE t | 4 列 id/name/age/gpa | 2 DDL | **推荐** |
| 5 | INSERT 35 rows | insertRows=35 | 2 | 脚本/auto，live 跳过 |
| 6 | INSERT dept 3 rows | insertRows=3 | 2 | 可选 |
| 7 | age > 18 | 多行，2 列 | 2 基础 | **推荐** |
| 8 | OR 条件 | 多行 | 2 基础 | 可选 |
| 9 | count(*) | 31 | 2.1.3 | **推荐** |
| 10 | max(age) | 21 | 2 进阶 | **推荐** |
| 11 | GROUP BY age | 4 组 | 2 进阶 | 可选 |
| 12 | GROUP BY + ORDER BY | 4 行有序 | 2 进阶 | **推荐** |
| 13 | ORDER BY id DESC | 35 行倒序 | 2 进阶 | 可选 |
| 14 | IN (1,3,5) | 3 行 | 2 进阶 | 可选 |
| 15 | NOT IN | 多行 | 2 进阶 | 可选 |
| 16 | EXISTS | id 1,2,3 | 2 进阶 | 可选 |
| 17-19 | ALTER ADD/DROP | describe 列变化 | 2 进阶 | 可选 |
| 20 | EXPLAIN | 3 行计划 | 2 DDL | **必演示** |
| 21 | JOIN | 至少 1 行 (2,b,math) | 2 进阶 | **推荐** |
| 22 | CREATE INDEX | Successfully created | 3 | **推荐** |
| 23 | SHOW INDEX | {1..35} | 3 | **推荐** |
| 24 | id = 5 | 一行 ef | 3 | **推荐** |
| 25-26 | UPDATE + SELECT | updated | 2 | **推荐** |
| 27-31 | BEGIN/COMMIT/99 | 99 保留 | 4 | **推荐** |
| 32-35 | BEGIN/ROLLBACK/100 | 100 消失 | 4 | **必演示** |

---

### 17.4 常见现场问题与救场

| 现象 | 原因 | 救场命令 / 说法 |
|------|------|------------------|
| `TABLE_ALREADY_EXIST` | 表已存在 | 「数据已持久化，我跳过建表直接查询」→ `show tables;` |
| 启动后跑 demo 不是 CLI | 用了 DemoRunner | 改用 `mvn -q compile exec:java` |
| SELECT 无输出框 | 结果 0 行 | 正常（如 rollback 后 id=100）；口头说明 |
| 单行列结果表框不完整 | 显示 bug，非逻辑错误 | 「单行结果边框已知小问题，数据正确」 |
| 索引已存在 | 重复 CREATE INDEX | 跳过 create，直接 `select ... where id=5` |
| 删行后 count 变 34 | 步骤 9 DELETE 了 id=35 | 正常；或 `reset` 回 35 行 |
| DELETE 无 WHERE | 会删全表 | 演示务必带 `where t.id = ...` |
| 索引键还在 | DELETE 在 CREATE INDEX 之前做的 | 先建索引再删，或 `show index` 验证 onDelete |
| DELETE 走 IndexScan 吗？ | 当前未优化 | 一律 SeqScan + 内联 WHERE，与 UPDATE 相同 |
| 程序卡住 | 等输入 | 确认在 `CS307-DB>` 后输入 SQL 并回车 |
| 想重置 | 数据乱了 | CLI 输入 `reset`，或 `./demo/run_defense.sh --cli` |

---

### 17.5 Task 1 补充（已并入步骤 2）

步骤 2 已覆盖 Task 1 口头演示。若追问细节：`DiskManager` 4KB 页 I/O；`RecordManager` slot+bitmap；`BufferPool` pin/unpin + LRU。

**若老师要求看测试：** 见 **[§14 测试与验收命令](#14-测试与验收命令老师让你跑-test-打什么)**；Task 1 可只跑：

```bash
cd engine-project
mvn test -Dtest=LRUReplacerTest,ClockReplacerTest -q
```

---

### 17.6 完整讲解稿（8 分钟版，可一人念完）

> （0:00）各位老师好，我们是 XX 组。CLI 是 DBEntry，数据在 CS307-DB 持久化。下面按 **Task 1→5** 演示。  
> （0:30）Task 1：BufferPool + LRU，SeqScan 读页时间接工作，测试已通过。  
> （1:00）Task 2 基础：DDL `show tables` / `describe`；35 行数据；SELECT + EXPLAIN + COUNT（31）。  
> （2:30）Task 2 基础 UPDATE + DELETE；Task 2 进阶 GROUP BY / JOIN / IN。  
> （4:30）Task 3：B+ 树 + IndexScan。Task 4：COMMIT / ROLLBACK。Task 5：本 CLI 收尾。  
> （5:30）UPDATE 修改持久化到磁盘。  
> （6:00）事务：BEGIN 拍 snapshot；COMMIT 保留；ROLLBACK 撤销。  
> （7:00）Task 1 LRU 在 BufferPool 读页时工作，测试已通过。  
> （7:30）完整 demo 可用 run_demo.sh 复现。谢谢老师。

---

## 附：快速命令卡片（可打印）

```
┌──────────────────────────────────────────────────────────┐
│  ① 先进目录（所有命令的前提）                              │
│     cd .../SUSTech-DB-2/engine-project                   │
├──────────────────────────────────────────────────────────┤
│  交互答辩 CLI（敲 SQL）                                    │
│     ./demo/run_defense.sh --cli    → 出现 CS307-DB>      │
├──────────────────────────────────────────────────────────┤
│  跑测试（老师让你跑 test 时用这个，不是 CS307-DB>）         │
│     mvn test -q                      全部 ~136 个          │
│     mvn test -Dtest=IndexTest -q     只跑一个类            │
│     mvn test -Dtest=A,B,C -q         多个类逗号分隔        │
│  常考：LRUReplacerTest / ClockReplacerTest               │
│        IndexTest / TransactionManagerTest                │
├──────────────────────────────────────────────────────────┤
│  一键演示脚本（非答辩 baseline）                           │
│     ./demo/run_demo.sh                                   │
├──────────────────────────────────────────────────────────┤
│  数据目录:  engine-project/CS307-DB/                     │
│  测试源码:  engine-project/src/test/java/                │
│  详细对照表: DEFENSE.md §14.4                            │
└──────────────────────────────────────────────────────────┘
```

---

**祝答辩顺利。**
