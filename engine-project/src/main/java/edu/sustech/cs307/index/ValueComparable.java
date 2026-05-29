package edu.sustech.cs307.index;

import edu.sustech.cs307.exception.DBException;
import edu.sustech.cs307.value.Value;
import edu.sustech.cs307.value.ValueComparer;

import java.util.Objects;

public final class ValueComparable implements Comparable<ValueComparable> {
    private final Value value;

    public ValueComparable(Value value) {
        this.value = value;
    }

    public Value getValue() {
        return value;
    }

    @Override
    public int compareTo(ValueComparable other) {
        try {
            return ValueComparer.compare(this.value, other.value);
        } catch (DBException e) {
            throw new RuntimeException(e);
        }
    }

    @Override
    public boolean equals(Object obj) {
        if (!(obj instanceof ValueComparable other)) {
            return false;
        }
        try {
            return ValueComparer.compare(this.value, other.value) == 0;
        } catch (DBException e) {
            return false;
        }
    }

    @Override
    public int hashCode() {
        return Objects.hash(value.type, value.value);
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
