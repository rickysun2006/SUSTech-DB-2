-- CS307 Project 2 Presentation Demo Script (35 rows in table t)
-- Run: cd engine-project && ./demo/run_demo.sh

-- [1] DDL
CREATE TABLE t (id int, name char, age int, gpa float);
CREATE TABLE dept (did int, dname char);
SHOW TABLES;
DESCRIBE t;

-- [2] Bulk insert: 35 rows (meets project requirement of 30+ rows)
INSERT INTO t (id, name, age, gpa) VALUES
(1, 'a', 18, 3.6),
(2, 'b', 19, 3.65),
(3, 'abb', 18, 3.86),
(4, 'abc', 19, 2.34),
(5, 'ef', 20, 3.25),
(6, 'bbc', 21, 3.2),
(7, 'c7', 18, 3.1),
(8, 'c8', 19, 3.2),
(9, 'c9', 20, 3.3),
(10, 'c10', 21, 3.4),
(11, 'c11', 18, 3.5),
(12, 'c12', 19, 3.6),
(13, 'c13', 20, 3.7),
(14, 'c14', 21, 3.8),
(15, 'c15', 18, 2.9),
(16, 'c16', 19, 3.0),
(17, 'c17', 20, 3.1),
(18, 'c18', 21, 3.2),
(19, 'c19', 18, 3.3),
(20, 'c20', 19, 3.4),
(21, 'c21', 20, 3.5),
(22, 'c22', 21, 3.6),
(23, 'c23', 18, 3.7),
(24, 'c24', 19, 3.8),
(25, 'c25', 20, 2.8),
(26, 'c26', 21, 2.9),
(27, 'c27', 18, 3.0),
(28, 'c28', 19, 3.1),
(29, 'c29', 20, 3.2),
(30, 'c30', 21, 3.3),
(31, 'c31', 18, 3.4),
(32, 'c32', 19, 3.5),
(33, 'c33', 20, 3.6),
(34, 'c34', 21, 3.7),
(35, 'c35', 18, 3.8);

INSERT INTO dept VALUES (1, 'cs'), (2, 'math'), (3, 'phys');

-- [3] Basic query: projection + filter + AND/OR
SELECT t.id, t.name FROM t WHERE t.age > 18;
SELECT t.id, t.name FROM t WHERE t.age = 19 OR t.gpa > 3.5;
SELECT count(*) FROM t WHERE t.age >= 18 AND t.gpa >= 3.0;

-- [3b] Aggregate + GROUP BY + ORDER BY
SELECT max(t.age) FROM t;
SELECT t.age, count(*) FROM t GROUP BY t.age;
SELECT t.age, max(t.gpa) FROM t GROUP BY t.age ORDER BY t.age;
SELECT t.id, t.name FROM t ORDER BY t.id DESC;

-- [3c] IN / EXISTS / ALTER TABLE
SELECT t.id, t.name FROM t WHERE t.id IN (1, 3, 5);
SELECT t.id FROM t WHERE t.id NOT IN (2, 4, 6);
SELECT t.id FROM t WHERE EXISTS (SELECT 1 FROM dept WHERE dept.did = t.id);
ALTER TABLE t ADD COLUMN remark char;
DESCRIBE t;
ALTER TABLE t DROP COLUMN remark;

-- [4] EXPLAIN query plan
EXPLAIN SELECT t.id, t.name FROM t WHERE t.age > 18;

-- [5] Nested Loop Join
SELECT t.id, t.name, dept.dname FROM t JOIN dept ON t.id = dept.did WHERE t.age > 18;

-- [6] B+ Tree Index
CREATE INDEX idx_t_id ON t (id);
SHOW INDEX idx_t_id;
SELECT t.id, t.name FROM t WHERE t.id = 5;

-- [7] UPDATE / DELETE (Task 2 DML, PDF Q&A)
UPDATE t SET t.name = 'updated' WHERE t.id = 1;
SELECT t.id, t.name FROM t WHERE t.id = 1;
DELETE FROM t WHERE t.id = 35;
SELECT count(*) FROM t;

-- [8] Transaction begin + commit + rollback demo
BEGIN;
INSERT INTO t (id, name, age, gpa) VALUES (99, 'txn', 22, 3.99);
SELECT t.id, t.name FROM t WHERE t.id = 99;
COMMIT;
SELECT t.id, t.name FROM t WHERE t.id = 99;

BEGIN;
INSERT INTO t (id, name, age, gpa) VALUES (100, 'rollback_me', 23, 2.0);
ROLLBACK;
SELECT t.id, t.name FROM t WHERE t.id = 100;
