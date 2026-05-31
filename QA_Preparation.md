# Project 2 数据库内核实现与答辩核心要点 (Q&A Preparation)

这份文档基于我们共同编写的代码以及队友近期提交的扩展模块，对答辩可能面临的技术原理和实现细节进行了从底层到上层的全面总结。请在答辩前提炼并掌握以下核心“黑话”与逻辑。

---

## 总体架构概念 (必说亮点)
我们在实现查询运算时，采用了经典的 **火山模型 (Volcano/Iterator Model)**。
1. `LogicalPlanner` 接收 SQL 抽象语法树（AST），翻译为逻辑计划树（Scan -> Join -> Filter -> Aggregate -> Sort -> Project）。
2. `PhysicalPlanner` 将逻辑树映射为具体的物理算子（`*Operator.java`）。
3. 所有物理查询算子都有一套迭代接口：`Begin()`, `Next()`, `Current()`, `hasNext()`。数据被“拉”着从磁盘一条条流向最终层。

---

## Task 1: 存储管理与缓冲池 (Storage Management)

### 1. LRUReplacer (LRU 替换算法)
*   **实现位置**: `LRUReplacer.java`
*   **原理**: 淘汰“最近最少使用”的内存页。
*   **代码逻辑**: 核心结构使用了两个 `HashSet` (`pinnedFrames`, `unpinnedFrames`) 以及一个双向链表 `LinkedList<Integer> LRUList`。
    *   当一页被 Unpin（释放）时，其帧号会被追加到 `LRUList` 尾部。
    *   当缓冲池满、需要寻找牺牲页 (`Victim()`) 时，直接从 `LRUList` 的头部 `removeFirst()` 取出（即最早进来的页）作为淘汰页。

### 2. ClockReplacer (时钟替换算法)
*   **实现位置**: `ClockReplacer.java`
*   **原理**: 近似 LRU，避免维护链表的开销，用环形数组（表盘）加上时钟指针扫描。
*   **代码逻辑**: 维护了状态数组 `status`（0=空, 1=锁定, 2=可淘汰）以及 `refBits`（引用位/访问位）。
    *   当页面被 Unpin 时，进入状态2，并将 `refBits` 设为 `true`。
    *   `Victim()` 执行时，时钟指针 `clockHand` 环形遍历：遇到 `refBits == true` 的，重置为 `false` 并将其放过（给第二次机会）；遇到 `refBits == false` 且状态为2的，直接淘汰该页并返回。

### 3. “脏页” (Dirty Page) 机制怎么处理的？
*   **脏页的作用**: 读写硬盘非常昂贵，当数据（Tuple）在内存的 Page 中被 INSERT、UPDATE 操作修改时，我们**不立刻将它写入磁盘**，而是给这个 Page 标记上 `dirty = true`。
*   **代码处理流程** (在 `BufferPool.java` 中):
    *   上侧算子修改完数据后，会调用 `unpin_page(position, true)` 告知释放该页，并且标记为脏，此时系统执行 `page.dirty |= is_dirty`。
    *   **何时刷盘 (Flush)**: 只有在以下三种情况才会把脏页写回磁盘并将 `dirty` 拨回 `false`：
        1. 缓冲池满了，这个 Page 不幸被 `Victim()` 挑中要被淘汰替换时（延迟落盘）；
        2. 被主动调用 `FlushPage()`（例如事务落盘或用户断开）。

---

## Task 2: 查询处理指令与运算 (Query Processing)

### 1. DDL 与 EXPLAIN (逻辑层解析)
*   **逻辑位置**: `LogicalPlanner` 以及对应的一票类似于 `AlterTableExecutor` 和 `ExplainExecutor`。
*   **Explain 是怎么做的**: EXPLAIN **绝不会去搜磁盘执行语句**。它只是建立完逻辑算子树（Logcial Operator Tree）后，自树根向下递归调用 `toString()` 打印出结构（如 `Project` -> `Filter` -> `TableScan`）。

### 2. DQL (SELECT): 过滤与运算 (Filter/WHERE)
*   **全表扫描 SeqScan (`SeqScanOperator.java`)**: 物理扫描过程是从表记录文件中拿到每一页的 Page，读取 Slot 被使用位的 Bitmap 决定逐条读取。性能为 O(N)。
*   **条件过滤 (`FilterOperator.java` & `ExpressionEvaluator.java`)**: 
    *   每次循环从下层（Scan或Join）拿到一条 `Tuple`（由它包含了字段定义和数据）。
    *   然后将该 `Tuple` 和 Parser 解析好的 Where 子句表达式送入 `ExpressionEvaluator`，利用递归比对（等值、大于小于、AND、OR），判断为 `true` 的被上报，`false` 被抛弃。

### 3. 进阶 Advanced 2.2: 聚合聚合计算 (COUNT/MAX/GROUP BY/ORDER BY)
*   **实现位置**: `AggregateOperator` 和 `SortOperator`。
*   **核心逻辑**: 排序需要在聚合之后。针对 `GROUP BY` 数据分组，我们在内存里用了一个类似于 `HashMap` （在记录上打平）的东西作缓冲汇总；每获取下一条新 Tuple，根据组的 Key 在缓冲中执行叠加 `count++` 分桶存贮。之后再执行 ORDER BY （借助 `LogicalSortOperator` 及 `ValueComparable`）执行内存排序。

### 4. 进阶 Advanced 2.2: Join 连接与复杂子查询
*   **嵌套循环连接 (Nested Loop Join)**: 
    *   这是两张表在 `ON` 后最经典的处理：对于**左表 (外表) 的每一行**，从头开始 `Begin()` 并遍历**右表 (内表) 的每一行**。一旦匹配，将两个 Tuple 字节拼凑合体为 `JoinTuple` 输出。
*   **子查询 (IN, EXISTS)**:
    *   你队友在 `ExpressionEvaluator` 专门实现了 `evaluateIn` 和 `evaluateExists`。针对 `EXISTS`，他封装了 `CorrelatedTuple` 用来同时绑定外部主查询和内部子查询的列环境名，一旦内层扫描扫出一条能用的行，立刻返回 `true`。

---

## Task 3: B+ Tree 索引 (Index)

这一部分是队友拿全20分进阶分的亮点。
*   **B+树怎么实现的**: 单独写了一个 `BPlusTree.java` 结构。这是一个手写多路平衡树，**所有真实的数据/行主键都被存放在叶子节点上**。并且叶子节点通过“双向链表”互相连接，以支持在引擎内进行从最小走到最大的范围扫描。
*   **优化整合机制**: 不仅实现了结构，更是写了一个拦截器叫 **`IndexScanOptimizer.java`**。如果有索引 `idx_id`，且用户查询 `WHERE id = xxx` 时，会在逻辑层将 `TableScan` 拦截，替换成 `BPlusTreeIndexScanOperator`，直接将 O(N) 下降到 O(log N)。

---

## Task 4: 事务设计 (Transaction - 挑战项 8 分)

很多组卡在事务的回滚上，而我们的代码使用的是非常实用硬核的**全目录级别系统快照技术**（配合 `TransactionManager.java`）：

*   **BEGIN（事务开始）**: 当开启事务时，为了获取此时刻的干净状态，首先对缓冲池 `BufferPool` 执行无差别落盘并清理所有的运行时缓存脏页，然后**物理上复制整个数据库磁盘存储目录 `CS307-DB` 的文件**作为临时 snapshot（系统级别的快照）。
*   **SAVEPOINT (保存点)**: 通过“栈”堆叠思想，每次设置新的 Savepoint 就再对当前目录存一次 Snapshot。
*   **ROLLBACK（事务回滚）**: 发生事务中断或者要求回滚时，程序直接提取 BEGIN 时（或指定 SavePoint 时）保存的那一份干净目录 Snapshot 文件，进行**本地文件级别强制覆盖**目前的读写工作目录。如此这般，直接物理阻断了由临时 Update / Insert 引发的一切错误变动。
*   **COMMIT**: 宣告执行成功不需再挽救，通知 `diskManager` 实地持久写盘，并在后台把临时生成的那些备用 snapshot 文件夹和所有 savepoint 标记删扫即可。

---

**答辩实战建议重点总结**
当你或者队友向助教展示时，遇到不同功能可以直接搬用这段核心黑话：
1. _"我们存储层对脏页的把控是严格基于 Unpin 入参结合 Victim 落盘隔离的。"_ 
2. _"我们使用了原生的火山模型迭代，遇到 IN 和Exists 子句，我们将内外层元组合并绑定在 CorrelatedTuple 中解决环境域查找问题。"_
3. _"针对回滚实现，我们创新使用了目录级别 Snapshot 深拷贝加 `BufferPool` 清空的技术，避开了撤销日志解析引发的不稳定隐患。"_