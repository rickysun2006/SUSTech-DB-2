package edu.sustech.cs307.index;

import edu.sustech.cs307.index.bptree.BPlusTree;
import edu.sustech.cs307.record.RID;
import edu.sustech.cs307.value.Value;

import java.util.Collections;
import java.util.Iterator;
import java.util.Map.Entry;

public class BPlusTreeIndex implements Index {
    private BPlusTree<ValueComparable, RID> tree;

    public BPlusTreeIndex() {
        this.tree = new BPlusTree<>();
    }

    public void insert(Value key, RID rid) {
        tree.insert(new ValueComparable(key), rid);
    }

    public void delete(Value key) {
        tree.delete(new ValueComparable(key));
    }

    public void clear() {
        this.tree = new BPlusTree<>();
    }

    public String printTree() {
        return tree.toString();
    }

    @Override
    public RID EqualTo(Value value) {
        return tree.search(new ValueComparable(value));
    }

    @Override
    public Iterator<Entry<Value, RID>> LessThan(Value value, boolean isEqual) {
        return Collections.emptyIterator();
    }

    @Override
    public Iterator<Entry<Value, RID>> MoreThan(Value value, boolean isEqual) {
        return Collections.emptyIterator();
    }

    @Override
    public Iterator<Entry<Value, RID>> Range(Value low, Value high, boolean leftEqual, boolean rightEqual) {
        return Collections.emptyIterator();
    }
}
