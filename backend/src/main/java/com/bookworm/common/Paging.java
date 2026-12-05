package com.bookworm.common;

import java.util.ArrayList;
import java.util.List;

/** Validated 0-based page request (size 1..100, default 20). */
public record Paging(int page, int size) {

    public static Paging of(Integer page, Integer size) {
        int p = page == null ? 0 : page;
        int s = size == null ? 20 : size;
        List<ErrorDetail> errors = new ArrayList<>();
        if (p < 0) {
            errors.add(new ErrorDetail("page", "must be >= 0"));
        }
        if (s < 1 || s > 100) {
            errors.add(new ErrorDetail("size", "must be between 1 and 100"));
        }
        if (!errors.isEmpty()) {
            throw ApiException.badRequest("Request validation failed", errors);
        }
        return new Paging(p, s);
    }

    public int offset() {
        return page * size;
    }

    /** Validates an optional {@code limit} query parameter (1..50, default 10). */
    public static int limit(Integer limit) {
        int l = limit == null ? 10 : limit;
        if (l < 1 || l > 50) {
            throw ApiException.badRequest("limit", "must be between 1 and 50");
        }
        return l;
    }
}
