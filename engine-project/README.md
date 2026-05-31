# 数据库引擎开发项目介绍


## 项目介绍：

本次项目基于提供的**Java框架**（已实现部分核心模块），完成一个简易数据库引擎的开发，包括：SQL语句解析、逻辑算子、物理算子、存储层设计、数据转换等模块。需要同学们读懂框架，并根据已给出的内容与代码样例，进行补充完善，并实现相关类似的功能。

**本仓库已实现的主要功能**（在框架基础上扩展）：

- 磁盘 I/O 读写、BufferPool（LRU / Clock 页替换）
- DDL：`CREATE TABLE`、`DROP TABLE`、`ALTER TABLE`、`CREATE/DROP INDEX`、`SHOW TABLES`、`DESCRIBE`、`EXPLAIN`
- DML：`INSERT`、`UPDATE`、**`DELETE`**
- 查询：`SELECT` 投影、WHERE 过滤（= / 比较 / AND / OR）、`COUNT` / `GROUP BY` / `MAX` / `MIN`、`ORDER BY`
- JOIN：Nested Loop Join；子查询 `IN` / `EXISTS`
- 索引：内存 B+ 树（等值查找 + **范围扫描 API**）；`IndexScanOptimizer` 对 `col = 常量` 做索引扫描优化
- 事务：`BEGIN` / `COMMIT` / `ROLLBACK` / `SAVEPOINT`（目录快照）
- CLI：`DBEntry`；批量演示：`DemoRunner` + `demo/presentation.sql`

## 项目搭建：

- 该项目基于```Maven```工程搭建，建议用过Intellij IDEA打开。 

- 成功导入maven所有依赖后，请在项目根目录，创建文件夹，命名为：```CS307-DB``` 最后项目层级如下显示：

  ```
  engine-project
  	- CS307-DB
  	- src
  	- pom.xml
  ```

## 使用项目：

**启动 CLI**（项目根目录 `engine-project/` 下）：

```bash
mvn -q compile exec:java
```

**跑答辩演示脚本**（会清空并重建 `CS307-DB/`）：

```bash
./demo/run_demo.sh
```

运行程序后，可以输入下面的指令尝试使用项目：

**create table**

```sql
create table t( id int, name char, age int, gpa float);
```

**insert**

```sql
insert into t (id, name, age, gpa) values (1, 'a', 18, 3.6);
insert into t (id, name, age, gpa) values (2, 'b', 19, 3.65);
insert into t (id, name, age, gpa) values (3, 'abb', 18, 3.86);
insert into t (id, name, age, gpa) values (4, 'abc', 19, 2.34);
insert into t (id, name, age, gpa) values (5, 'ef', 20, 3.25);
insert into t (id, name, age, gpa) values (6, 'bbc', 21, 3.20);
```

**select**

```sql
select * from t;
select * from t where t.age = 19;
```

**update / delete**

```sql
update t set t.name = 'apple' where t.id = 1;
delete from t where t.id = 2;
```

**索引与事务（示例）**

```sql
create index idx_t_id on t (id);
select t.id from t where t.id = 5;
begin;
insert into t values (99, 'z', 22, 3.0);
rollback;
```

更完整的演示步骤见仓库根目录 **`DEFENSE.md`** 第 17 节。

## 问题反馈：

如果读者有任何问题，可以提出issue。但由于一些**未能给出**的功能会用作教学要求中的任务，但在已实现的功能中，如若发现项目框架本身可能存在的bug，欢迎提出pull request。
