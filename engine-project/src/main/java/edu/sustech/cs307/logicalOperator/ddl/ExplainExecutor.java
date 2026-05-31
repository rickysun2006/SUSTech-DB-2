package edu.sustech.cs307.logicalOperator.ddl;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.logicalOperator.LogicalOperator;
import edu.sustech.cs307.logicalOperator.PlanPrinter;
import edu.sustech.cs307.optimizer.LogicalPlanner;
import edu.sustech.cs307.system.DBManager;
import net.sf.jsqlparser.statement.ExplainStatement;
import net.sf.jsqlparser.statement.Statement;
import net.sf.jsqlparser.statement.select.Select;
import org.pmw.tinylog.Logger;

import java.util.List;

/**
 * {@code EXPLAIN SELECT ...} 语句执行器，输出 SELECT 的逻辑计划文本。
 * <p>
 * <b>对应 SQL</b>：
 * <pre>
 * EXPLAIN SELECT ...;
 * </pre>
 * 当前<b>仅支持</b>内层语句为 {@link Select}；EXPLAIN INSERT/UPDATE 等会抛不支持异常。
 * <p>
 * <b>在 LogicalPlanner 中的位置</b>：
 * 不返回 {@code LogicalOperator} 给上层执行引擎，而是本类内部调用
 * {@link LogicalPlanner#handleSelect} 构建计划后格式化输出，<b>不调用 PhysicalPlanner</b>，
 * 也不实际执行查询。
 * <p>
 * <b>元数据与磁盘变更</b>：
 * <b>无</b>。仅读取 catalog（如 {@code handleSelect} 中 TableScan 校验表存在、
 * IndexScanOptimizer 查索引元数据），不读写数据页。
 * <p>
 * <b>输出流程</b>：
 * <ol>
 *   <li>{@code handleSelect} 生成逻辑计划根；</li>
 *   <li>{@link PlanPrinter#formatPlan} 转为根→叶的多行字符串（详见 {@link PlanPrinter} JavaDoc）；</li>
 *   <li>每行 {@code Logger.info} 打印到控制台。</li>
 * </ol>
 *
 * @see PlanPrinter
 * @see edu.sustech.cs307.optimizer.LogicalPlanner#handleSelect
 */
public class ExplainExecutor implements DMLExecutor {

    private final ExplainStatement explainStatement;
    private final DBManager dbManager;

    public ExplainExecutor(ExplainStatement explainStatement, DBManager dbManager) {
        this.explainStatement = explainStatement;
        this.dbManager = dbManager;
    }

    @Override
    public void execute() throws DBException {
        Statement inner = explainStatement.getStatement();
        if (!(inner instanceof Select selectStmt)) {
            throw new DBException(ExceptionTypes.UnsupportedCommand("EXPLAIN only supports SELECT statements"));
        }
        LogicalOperator plan = LogicalPlanner.handleSelect(dbManager, selectStmt);
        List<String> lines = PlanPrinter.formatPlan(plan);
        for (String line : lines) {
            Logger.info(line);
        }
    }
}
