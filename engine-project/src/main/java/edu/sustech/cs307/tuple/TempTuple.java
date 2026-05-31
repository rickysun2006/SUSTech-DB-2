package edu.sustech.cs307.tuple;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.meta.TabCol;
import edu.sustech.cs307.value.Value;

import java.util.ArrayList;
import java.util.List;

/**
 * 临时元组（TempTuple）：仅持有有序 {@link Value} 列表、不含列名 Schema 的轻量元组。
 * <p>
 * 主要用于 INSERT 语句执行路径：解析器将 VALUES 子句中的字面量转为 {@code List<Value>}，
 * 再包装为 {@code TempTuple} 传递给存储层写入。
 * 由于临时元组没有 (表名, 列名) 信息，{@link #getValue(TabCol)} 会抛出异常，
 * 调用方应直接使用 {@link #getValues()} 按位置访问。
 * </p>
 *
 * @see TableTuple 带 Schema 和物理记录的正式表元组
 */
public class TempTuple extends Tuple {
    /** 按 INSERT 列顺序排列的值列表。 */
    private List<Value> values;

    /**
     * @param values INSERT VALUES 子句解析出的值列表
     */
    public TempTuple(List<Value> values) {
        this.values = values;
    }

    /**
     * 临时元组不支持按列名访问——没有 TabCol Schema。
     *
     * @throws DBException 始终抛出 {@link ExceptionTypes#GET_VALUE_FROM_TEMP_TUPLE}
     */
    @Override
    public Value getValue(TabCol tabCol) throws DBException {
        throw new DBException(ExceptionTypes.GetValueFromTempTuple());
    }

    /** 临时元组无 Schema，返回 null。 */
    @Override
    public TabCol[] getTupleSchema() {
        return null;
    }

    /** @return 值列表的数组形式，供 INSERT 写入使用 */
    @Override
    public Value[] getValues() throws DBException {
        return this.values.toArray(new Value[0]);
    }
}
