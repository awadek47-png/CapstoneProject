package com.bookworm.common;

import java.util.List;

/** Pagination envelope {@code { content, page, size, totalElements, totalPages }} (0-based page). */
public record PageResponse<T>(List<T> content, int page, int size, long totalElements, int totalPages) {

    public static <T> PageResponse<T> of(List<T> content, int page, int size, long total) {
        int pages = (int) ((total + size - 1) / size);
        return new PageResponse<>(content, page, size, total, pages);
    }
}
