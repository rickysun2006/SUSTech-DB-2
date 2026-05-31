-- Defense seed: fixed baseline for interactive presentation (步骤 2–9).
-- Does NOT run UPDATE / INDEX / transaction demos — those are live in DEFENSE.md steps 10–12.
-- Run: ./demo/run_defense.sh

CREATE TABLE t (id int, name char, age int, gpa float);
CREATE TABLE dept (did int, dname char);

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
