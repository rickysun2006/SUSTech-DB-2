package edu.sustech.cs307.physicalOperator;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.meta.ColumnMeta;
import edu.sustech.cs307.meta.TabCol;
import edu.sustech.cs307.tuple.AggregateTuple;
import edu.sustech.cs307.tuple.Tuple;
import edu.sustech.cs307.value.Value;
import edu.sustech.cs307.value.ValueComparer;
import edu.sustech.cs307.value.ValueType;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.Function;
import net.sf.jsqlparser.schema.Column;
import net.sf.jsqlparser.statement.select.SelectItem;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 聚合（Aggregation）物理算子，实现 {@code COUNT}、{@code MAX}、{@code MIN} 及 {@code GROUP BY}。
 * <p>
 * <b>Volcano 模型中的角色</b>：一元算子，但属于<b>物化算子（Blocking Operator）</b>——
 * 在首次 {@code hasNext()} 时通过 {@link #evaluateAggregations()} 读尽子算子全部输入，
 * 在内存 {@code LinkedHashMap} 中按分组键累加，之后像迭代器一样逐组输出 {@link AggregateTuple}。
 * 打破了纯流水线：子算子在聚合阶段被一次性消费完毕。
 * </p>
 * <p>
 * <b>与上下游算子的关系</b>：
 * <ul>
 *   <li><b>上游</b>：通常是 Filter 之后的 Scan/Join 结果（已过滤的宽表行）；</li>
 *   <li><b>下游</b>：Sort（ORDER BY 在聚合之后）、Project，或执行引擎；</li>
 *   <li><b>逻辑对应</b>：{@code LogicalAggregateOperator}，与 LogicalProjectOperator 互斥构建
 *       （有聚合函数或 GROUP BY 时走 Aggregate，否则走 Project）。</li>
 * </ul>
 * </p>
 * <p>
 * <b>分组与聚合流程</b>：
 * <ol>
 *   <li>对每行输入计算 GROUP BY 表达式值，拼接为 groupKey；</li>
 *   <li>同一 groupKey 对应一个 {@link GroupAccumulator}，累加 COUNT/MAX/MIN；</li>
 *   <li>扫描结束后将每个 GroupAccumulator 转为 AggregateTuple 存入 resultTuples；</li>
 *   <li>无 GROUP BY 时 groupKey 恒为 ""，全表视为一组，输出一行聚合结果。</li>
 * </ol>
 * </p>
 * <p>
 * <b>Task 对应关系</b>：
 * <ul>
 *   <li><b>Task 2 基础（10 分 Q&A）</b>：{@code COUNT(*)} 及带 WHERE 的条件计数；</li>
 *   <li><b>Task 2 进阶</b>：{@code MAX}/{@code MIN}、{@code GROUP BY} 多组输出。</li>
 * </ul>
 * </p>
 *
 * @see AggregateTuple
 */
public class AggregateOperator implements PhysicalOperator {

    /** 子算子，提供待聚合的原始行 */
    private final PhysicalOperator child;
    /** SELECT 列表项（聚合函数或 GROUP BY 列） */
    private final List<SelectItem<?>> selectItems;
    /** GROUP BY 表达式列表；空列表表示全局聚合 */
    private final List<Expression> groupByExprs;
    /** 输出列的 (表名, 列名) 描述，用于构造 AggregateTuple */
    private final List<TabCol> outputSchema;

    /** 物化后的聚合结果行列表 */
    private List<AggregateTuple> resultTuples = new ArrayList<>();
    /** 当前输出结果在 resultTuples 中的下标 */
    private int currentIndex;
    /** 当前输出的元组 */
    private Tuple currentTuple;
    /** 是否已完成对子算子的一次性扫描与聚合计算 */
    private boolean isEvaluated;
    /** 算子是否已 Begin */
    private boolean isOpen;

    /**
     * 构造聚合算子。
     *
     * @param child         子算子
     * @param selectItems   SELECT 中的列/聚合函数项
     * @param groupByExprs  GROUP BY 表达式；null 时视为无分组
     * @param outputSchema  输出 Schema 描述
     */
    public AggregateOperator(PhysicalOperator child, List<SelectItem<?>> selectItems,
                             List<Expression> groupByExprs, List<TabCol> outputSchema) {
        this.child = child;
        this.selectItems = selectItems;
        this.groupByExprs = groupByExprs == null ? List.of() : groupByExprs;
        this.outputSchema = outputSchema;
    }

    /**
     * Volcano 探测：若尚未聚合则先触发 evaluateAggregations()，再判断 resultTuples 是否还有未输出行。
     */
    @Override
    public boolean hasNext() throws DBException {
        if (!isOpen) {
            return false;
        }
        if (!isEvaluated) {
            evaluateAggregations();
        }
        return currentIndex < resultTuples.size();
    }

    /**
     * Volcano 打开：初始化子算子并清空聚合结果缓存。
     */
    @Override
    public void Begin() throws DBException {
        child.Begin();
        resultTuples = new ArrayList<>();
        currentIndex = 0;
        currentTuple = null;
        isEvaluated = false;
        isOpen = true;
    }

    /**
     * Volcano 前进：从物化结果列表中取下一组聚合行。
     */
    @Override
    public void Next() throws DBException {
        if (!hasNext()) {
            currentTuple = null;
            return;
        }
        currentTuple = resultTuples.get(currentIndex);
        currentIndex++;
    }

    /**
     * Volcano 读取：返回当前聚合结果元组。
     */
    @Override
    public Tuple Current() {
        return currentTuple;
    }

    /**
     * Volcano 关闭：关闭子算子并重置物化状态。
     */
    @Override
    public void Close() {
        child.Close();
        resultTuples = new ArrayList<>();
        currentIndex = 0;
        currentTuple = null;
        isEvaluated = false;
        isOpen = false;
    }

    /**
     * 根据 outputSchema 推断每列的类型与长度，构造输出 ColumnMeta 列表。
     */
    @Override
    public ArrayList<ColumnMeta> outputSchema() {
        ArrayList<ColumnMeta> result = new ArrayList<>();
        int offset = 0;
        for (TabCol tc : outputSchema) {
            ValueType type = inferOutputType(tc);
            int len = type == ValueType.CHAR ? Value.CHAR_SIZE : 8;
            result.add(new ColumnMeta(
                    tc.getTableName() != null ? tc.getTableName() : "",
                    tc.getColumnName(),
                    type,
                    len,
                    offset));
            offset += len;
        }
        return result;
    }

    /**
     * 根据列名前缀推断聚合结果类型：COUNT → INTEGER，MAX/MIN → FLOAT。
     */
    private ValueType inferOutputType(TabCol tabCol) {
        String name = tabCol.getColumnName();
        if (name != null && name.startsWith("COUNT(")) {
            return ValueType.INTEGER;
        }
        if (name != null && (name.startsWith("MAX(") || name.startsWith("MIN("))) {
            return ValueType.FLOAT;
        }
        return ValueType.INTEGER;
    }

    /**
     * 核心物化逻辑：读尽子算子所有行，按分组键累加，生成 resultTuples。
     * <p>
     * 使用 LinkedHashMap 保持分组插入顺序，便于 ORDER BY 前的稳定输出。
     * </p>
     */
    private void evaluateAggregations() throws DBException {
        Map<String, GroupAccumulator> groups = new LinkedHashMap<>();

        // Volcano 拉取：循环消费子算子直到耗尽
        while (child.hasNext()) {
            child.Next();
            Tuple inputTuple = child.Current();
            if (inputTuple == null) {
                continue;
            }
            String groupKey = buildGroupKey(inputTuple);
            GroupAccumulator accumulator = groups.get(groupKey);
            if (accumulator == null) {
                groups.put(groupKey, new GroupAccumulator(inputTuple));
            } else {
                accumulator.accumulateRow(inputTuple);
            }
        }

        resultTuples = new ArrayList<>();
        for (GroupAccumulator accumulator : groups.values()) {
            resultTuples.add(accumulator.toTuple());
        }
        isEvaluated = true;
        currentIndex = 0;
    }

    /**
     * 将 GROUP BY 各表达式的求值结果拼接为分组键字符串。
     * 无 GROUP BY 时返回空串，表示全局唯一分组。
     */
    private String buildGroupKey(Tuple tuple) throws DBException {
        if (groupByExprs.isEmpty()) {
            return "";
        }
        StringBuilder keyBuilder = new StringBuilder();
        for (Expression expr : groupByExprs) {
            Value value = tuple.evaluateExpression(expr);
            keyBuilder.append(formatKeyPart(value)).append('|');
        }
        return keyBuilder.toString();
    }

    /** 将 Value 格式化为 "类型:值" 字符串，null 统一为 "null" */
    private static String formatKeyPart(Value value) {
        if (value == null || value.value == null) {
            return "null";
        }
        return value.type + ":" + value.value;
    }

    /** 提取聚合函数的参数表达式；COUNT(*) 时返回 null */
    private static Expression getFunctionArgument(Function function) {
        if (function.isAllColumns()) {
            return null;
        }
        if (function.getParameters() == null || function.getParameters().isEmpty()) {
            return null;
        }
        return (Expression) function.getParameters().get(0);
    }

    /** 深拷贝 Value，避免累加器内部状态被外部修改 */
    private static Value cloneValue(Value value) {
        return new Value(value.value, value.type);
    }

    /**
     * 单个分组的累加器，维护 GROUP BY 列值及各 SELECT 项的 COUNT/MAX/MIN 状态。
     */
    private final class GroupAccumulator {
        /** 本组的 GROUP BY 列值 */
        private final List<Value> groupValues = new ArrayList<>();
        /** 各 SELECT 项的 COUNT 计数 */
        private final int[] counts;
        /** 各 SELECT 项的 MAX 当前值 */
        private final Value[] maxValues;
        /** MAX 是否已初始化（首行可能为 NULL，需区分） */
        private final boolean[] maxInitialized;
        /** 各 SELECT 项的 MIN 当前值 */
        private final Value[] minValues;
        /** MIN 是否已初始化 */
        private final boolean[] minInitialized;

        /** 以第一行初始化分组键并累加该行 */
        private GroupAccumulator(Tuple firstTuple) throws DBException {
            for (Expression expr : groupByExprs) {
                groupValues.add(firstTuple.evaluateExpression(expr));
            }
            counts = new int[selectItems.size()];
            maxValues = new Value[selectItems.size()];
            maxInitialized = new boolean[selectItems.size()];
            minValues = new Value[selectItems.size()];
            minInitialized = new boolean[selectItems.size()];
            accumulateRow(firstTuple);
        }

        /** 对一行输入更新所有聚合函数状态 */
        void accumulateRow(Tuple tuple) throws DBException {
            for (int i = 0; i < selectItems.size(); i++) {
                SelectItem<?> selectItem = selectItems.get(i);
                if (selectItem.getExpression() instanceof Function function) {
                    accumulateFunction(tuple, i, function);
                }
            }
        }

        /** 根据函数名分发 COUNT / MAX / MIN 的累加逻辑 */
        private void accumulateFunction(Tuple tuple, int index, Function function) throws DBException {
            String name = function.getName();
            if (name.equalsIgnoreCase("COUNT")) {
                counts[index]++;
                return;
            }
            Expression argExpr = getFunctionArgument(function);
            // COUNT(*) 无参数时用常数 1；否则对参数列求值
            Value value = argExpr == null ? new Value(1L) : tuple.evaluateExpression(argExpr);
            if (value == null) {
                return; // SQL 语义：聚合忽略 NULL 参与值（COUNT 已在上面 +1）
            }
            if (name.equalsIgnoreCase("MAX")) {
                if (!maxInitialized[index] || ValueComparer.compare(value, maxValues[index]) > 0) {
                    maxValues[index] = cloneValue(value);
                    maxInitialized[index] = true;
                }
            } else if (name.equalsIgnoreCase("MIN")) {
                if (!minInitialized[index] || ValueComparer.compare(value, minValues[index]) < 0) {
                    minValues[index] = cloneValue(value);
                    minInitialized[index] = true;
                }
            } else {
                throw new DBException(ExceptionTypes.NotSupportedOperation(function));
            }
        }

        /** 将累加器状态转为最终输出的 AggregateTuple */
        AggregateTuple toTuple() throws DBException {
            List<Value> results = new ArrayList<>();
            for (int i = 0; i < selectItems.size(); i++) {
                SelectItem<?> selectItem = selectItems.get(i);
                if (selectItem.getExpression() instanceof Column column) {
                    results.add(resolveGroupColumnValue(column));
                } else if (selectItem.getExpression() instanceof Function function) {
                    results.add(getAggregateValue(i, function));
                } else {
                    throw new DBException(ExceptionTypes.NotSupportedOperation(selectItem.getExpression()));
                }
            }
            return new AggregateTuple(outputSchema, results);
        }

        /** SELECT 中的 GROUP BY 列：从 groupValues 中取对应值 */
        private Value resolveGroupColumnValue(Column column) throws DBException {
            if (groupByExprs.isEmpty()) {
                throw new DBException(ExceptionTypes.NotSupportedOperation(column));
            }
            int index = findGroupIndex(column);
            return cloneValue(groupValues.get(index));
        }

        /** 在 groupByExprs 中查找与 SELECT 列匹配的 GROUP BY 表达式下标 */
        private int findGroupIndex(Column column) {
            for (int i = 0; i < groupByExprs.size(); i++) {
                Expression groupExpr = groupByExprs.get(i);
                if (groupExpr instanceof Column groupColumn
                        && groupColumn.getColumnName().equalsIgnoreCase(column.getColumnName())) {
                    String table = column.getTable() != null ? column.getTable().getName() : null;
                    String groupTable = groupColumn.getTable() != null ? groupColumn.getTable().getName() : null;
                    if (table == null || groupTable == null || table.equalsIgnoreCase(groupTable)) {
                        return i;
                    }
                }
            }
            return 0;
        }

        /** 读取第 index 个 SELECT 项的最终聚合值 */
        private Value getAggregateValue(int index, Function function) throws DBException {
            String name = function.getName();
            if (name.equalsIgnoreCase("COUNT")) {
                return new Value((long) counts[index]);
            }
            if (name.equalsIgnoreCase("MAX")) {
                if (!maxInitialized[index]) {
                    return new Value(0L); // 无有效值时的占位
                }
                return cloneValue(maxValues[index]);
            }
            if (name.equalsIgnoreCase("MIN")) {
                if (!minInitialized[index]) {
                    return new Value(0L);
                }
                return cloneValue(minValues[index]);
            }
            throw new DBException(ExceptionTypes.NotSupportedOperation(function));
        }
    }
}
