package edu.sustech.cs307.meta;

public class TabCol {
    private String tableName;
    private String columnName;

    public TabCol(String tableName, String columnName) {
        this.tableName = tableName;
        this.columnName = columnName;
    }

    public String getTableName() {
        return tableName;
    }

    public String getColumnName() {
        return columnName;
    }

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
