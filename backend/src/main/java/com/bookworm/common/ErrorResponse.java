package com.bookworm.common;

import java.util.List;
import java.util.UUID;
import org.slf4j.MDC;

/** The API Error model: {@code code}, {@code message}, {@code details[]}, {@code traceId}. */
public record ErrorResponse(String code, String message, List<ErrorDetail> details, String traceId) {

    public static ErrorResponse of(String code, String message, List<ErrorDetail> details) {
        String traceId = MDC.get(TraceIdFilter.KEY);
        if (traceId == null) {
            traceId = UUID.randomUUID().toString().replace("-", "").substring(0, 16);
        }
        return new ErrorResponse(code, message, details == null ? List.of() : details, traceId);
    }
}
