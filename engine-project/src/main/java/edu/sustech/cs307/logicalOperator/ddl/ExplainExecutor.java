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
