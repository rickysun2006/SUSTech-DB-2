package edu.sustech.cs307.meta;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonProperty;

public class IndexMeta {
    @JsonProperty("indexName")
    public String indexName;

    @JsonProperty("columnName")
    public String columnName;

    @JsonProperty("type")
    public TableMeta.IndexType type;

    public IndexMeta() {
        this.type = TableMeta.IndexType.BTREE;
    }

    @JsonCreator
    public IndexMeta(@JsonProperty("indexName") String indexName,
                     @JsonProperty("columnName") String columnName,
                     @JsonProperty("type") TableMeta.IndexType type) {
        this.indexName = indexName;
        this.columnName = columnName;
        this.type = type == null ? TableMeta.IndexType.BTREE : type;
    }
}
