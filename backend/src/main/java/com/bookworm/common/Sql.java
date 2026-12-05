package com.bookworm.common;

import java.util.Collection;
import java.util.List;

/** Helpers for {@code IN (:list)} parameters (an empty list would produce invalid SQL). */
public final class Sql {

    private Sql() {
    }

    public static List<Long> ids(Collection<Long> values) {
        return values.isEmpty() ? List.of(-1L) : List.copyOf(values);
    }

    public static List<String> strings(Collection<String> values) {
        return values.isEmpty() ? List.of("-") : List.copyOf(values);
    }
}
