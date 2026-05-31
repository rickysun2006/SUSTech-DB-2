package edu.sustech.cs307.tuple;

import edu.sustech.cs307.meta.TabCol;
import edu.sustech.cs307.meta.TableMeta;
import edu.sustech.cs307.record.RID;
import edu.sustech.cs307.record.Record;
import edu.sustech.cs307.value.Value;
import edu.sustech.cs307.value.ValueType;

import java.util.ArrayList;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.exception.ExceptionTypes;
import edu.sustech.cs307.meta.ColumnMeta;

import io.netty.buffer.ByteBuf;

/**
 * 表元组（TableTuple）：将磁盘上的定长/变长记录（{@link Record}）映射为逻辑上的“一行数据”。
 * <p>
 * 在存储层，每条记录是一段连续的字节序列；在逻辑层，SQL 引擎需要按列名访问各字段的值。
 * {@code TableTuple} 正是连接这两层的桥梁：它持有 {@link TableMeta} 中定义的列布局信息
 * （{@code offset}、{@code len}、{@link ValueType}），从 {@link Record} 中按偏移量切片读取字节，
 * 再反序列化为 {@link Value} 对象供上层算子（Filter、Join、Project 等）使用。
 * </p>
 *
 * <h3>字节 → 列值的解码流程（答辩要点）</h3>
 * <ol>
 *   <li>调用方传入 {@link TabCol}（表名 + 列名）定位目标列；</li>
 *   <li>通过 {@link TableMeta#getColumnMeta(String)} 查得 {@link ColumnMeta}，
 *       其中 {@code offset} 表示该列在记录字节块中的起始位置，
 *       {@code len} 表示该列占用的字节长度（INTEGER/FLOAT 固定 8 字节，CHAR 固定 64 字节）；</li>
 *   <li>调用 {@link Record#GetColumnValue(int, int)}，从底层 {@link ByteBuf} 中
 *       截取 {@code [offset, offset+len)} 区间的原始字节；</li>
 *   <li>{@link #convertByteBufToValue(ByteBuf, ValueType)} 按类型解析：
 *       INTEGER → {@code getLong(0)}，FLOAT → {@code getDouble(0)}，
 *       CHAR → 读取 64 字节 UTF-8 字符序列（与 {@link Value#ToByte()} 编码对称）。</li>
 * </ol>
 *
 * <h3>与 RID 的关系</h3>
 * <p>
 * 每个 {@code TableTuple} 还绑定一个 {@link RID}（Record ID），
 * 用于唯一标识该记录在表文件中的物理位置（页号 + 槽号）。
 * 索引扫描（Task 3）通过 B+ 树查得 RID 后，再借助 {@code TableTuple} 读取完整行。
 * </p>
 *
 * @see Tuple 元组抽象基类，提供表达式求值等通用能力
 * @see ColumnMeta 列元数据，定义 offset/len/type
 * @see Record 底层字节记录
 */
public class TableTuple extends Tuple {
    /** 逻辑表名，用于列引用时的表名匹配（多表 JOIN 场景下区分同名列）。 */
    private final String tableName;
    /** 表级元数据，包含所有列的 offset/len/type 及索引信息。 */
    private final TableMeta tableMeta;
    /** 底层物理记录，存储该行全部列的原始字节。 */
    private final Record record;
    /** 记录在存储引擎中的物理地址标识。 */
    private final RID rid;

    /**
     * 构造一个绑定到具体物理记录的表元组。
     *
     * @param tableName  表名
     * @param tableMeta  表元数据（含列布局）
     * @param record     已加载的物理记录
     * @param rid        记录在表中的 RID
     */
    public TableTuple(String tableName, TableMeta tableMeta, Record record, RID rid) {
        this.tableName = tableName;
        this.tableMeta = tableMeta;
        this.record = record;
        this.rid = rid;
    }

    /**
     * 按列名从物理记录中解码出一个 {@link Value}。
     * <p>
     * 核心步骤：TabCol → ColumnMeta → (offset, len) → Record.GetColumnValue → 类型转换。
     * 若 {@code tabCol} 指定的表名与当前元组表名不一致，或列不存在，返回 {@code null}
     * （表示该列不属于本元组，由 {@link JoinTuple}/{@link CorrelatedTuple} 转发到其他子元组）。
     * </p>
     *
     * @param tabCol 目标列的 (表名, 列名) 标识
     * @return 解码后的列值；列不属于本表时返回 null
     */
    @Override
    public Value getValue(TabCol tabCol) throws DBException {
        if (tabCol.getTableName() != null && !tabCol.getTableName().equals(tableName)) {
            return null;
        }
        ColumnMeta columnMeta = tableMeta.getColumnMeta(tabCol.getColumnName());
        if (columnMeta == null) {
            return null;
        }
        // 从 ColumnMeta 取得列在记录中的字节偏移与长度——这是定长记录布局的关键
        int offset = columnMeta.getOffset();
        int len = columnMeta.getLen();
        // 从 Record 的 ByteBuf 中切片读取该列的原始字节
        ByteBuf columnValueBuf = record.GetColumnValue(offset, len);
        return convertByteBufToValue(columnValueBuf, columnMeta.type);
    }

    /**
     * 将列切片字节缓冲区反序列化为强类型 {@link Value}。
     * <p>
     * 解码规则与 {@link Value#FromByte(byte[], ValueType)} / {@link Value#ToByte()} 保持一致，
     * 保证写入与读取的对称性。CHAR 类型固定读取 64 字节（含长度前缀的 UTF-8 编码）。
     * </p>
     *
     * @param byteBuf    列切片 ByteBuf（从 offset 起 len 字节）
     * @param columnType 列的数据类型
     * @return 对应的 Value 对象
     * @throws DBException 遇到不支持的数据类型时抛出
     */
    private Value convertByteBufToValue(ByteBuf byteBuf, ValueType columnType) throws DBException {
        if (columnType == ValueType.INTEGER) {
            return new Value(byteBuf.getLong(0));
        } else if (columnType == ValueType.CHAR) {
            return new Value(byteBuf.getCharSequence(0, 64, java.nio.charset.StandardCharsets.UTF_8).toString());
        } else if (columnType == ValueType.FLOAT) {
            return new Value(byteBuf.getDouble(0));
        } else {
            throw new DBException(ExceptionTypes.UnsupportedValueType(columnType));
        }
    }

    /**
     * 返回本元组的完整列模式（Schema），顺序与 {@link TableMeta#columns_list} 一致。
     * 每条记录对应一个 TabCol（表名 + 列名）。
     *
     * @return 本表所有列的 TabCol 数组
     */
    @Override
    public TabCol[] getTupleSchema() {
        ArrayList<TabCol> result = new ArrayList<TabCol>();
        for (ColumnMeta columnMeta : tableMeta.columns_list) {
            TabCol tabCol = new TabCol(columnMeta.tableName, columnMeta.name);
            result.add(tabCol);
        }
        return result.toArray(new TabCol[0]);

    }

    /**
     * 按 Schema 顺序批量解码所有列值，常用于 INSERT 校验、全行输出等场景。
     *
     * @return 与 columns_list 顺序对应的 Value 数组
     */
    @Override
    public Value[] getValues() throws DBException {
        ArrayList<Value> values = new ArrayList<>();
        for (ColumnMeta columnMeta : this.tableMeta.columns_list) {
            TabCol tabCol = new TabCol(columnMeta.tableName, columnMeta.name);
            Value value = getValue(tabCol);
            values.add(value);
        }
        return values.toArray(new Value[0]);
    }

    /** @return 本元组对应记录在存储层中的 RID */
    public RID getRID() {
        return this.rid;
    }

    /** @return 本元组所属的逻辑表名 */
    public String getTableName() {
        return this.tableName;
    }
}
