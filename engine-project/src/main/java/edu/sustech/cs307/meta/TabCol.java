package edu.sustech.cs307.meta;

/**
 * 表列标识符（TabCol）：用 (表名, 列名) 二元组唯一标识一个列引用。
 * 
 * 在 SQL 解析后，列引用（如 emp.name、dept_id）被转换为 TabCol，
 * 作为 Tuple#getValue 的参数，
 * 在各算子（Filter、Join、Project）和表达式求值器中传递。
 * 
 *
 * <h3>使用场景</h3>
 * 
 *   单表查询：tableName 可为 null 或物理表名
 *   多表 JOIN：必须带 tableName 以消歧同名列
 *   相关子查询：外层列与内层列通过 TabCol 区分
 * 
 *
 * 
 * 实现了 #equals 和 #hashCode，可用于 HashMap 键或集合去重。
 * 
 * * 相关：Tuple#getValue（按 TabCol 取列值）
 * 相关：ColumnMeta（列的物理布局元数据）
 */
public class TabCol {
    /** 表名；null 表示不限制表（单表或已消歧场景）。 */
    private String tableName;
    /** 列名。 */
    private String columnName;

    /**
     * @param tableName  表名（可为 null）
     * @param columnName 列名
     */
    public TabCol(String tableName, String columnName) {
        this.tableName = tableName;
        this.columnName = columnName;
    }

    /** @return 表名 */
    public String getTableName() {
        return tableName;
    }

    /** @return 列名 */
    public String getColumnName() {
        return columnName;
    }

    /** 按 tableName 和 columnName 的值相等性判断。 */
    @Override
    public boolean equals(Object obj) {
        if (this == obj) return true;
        if (obj == null || getClass() != obj.getClass()) return false;
        TabCol tabCol = (TabCol) obj;
        return java.util.Objects.equals(tableName, tabCol.tableName) && java.util.Objects.equals(columnName, tabCol.columnName);
    }

    @Override
    public int hashCode() {
        int result = tableName != null ? tableName.hashCode() : 0;
        result = 31 * result + (columnName != null ? columnName.hashCode() : 0);
        return result;
    }
}
