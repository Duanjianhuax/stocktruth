package com.stocktruth.erp.common;

import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.UUID;

@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler(BizException.class)
    public ResponseEntity<ApiError> handleBiz(BizException e, HttpServletRequest req) {
        String traceId = traceId(req);
        log.warn("biz error {} {} -> {} ({})", req.getMethod(), req.getRequestURI(), e.getCode(), traceId);
        return ResponseEntity.status(e.getHttpStatus())
                .body(new ApiError(e.getCode(), e.getMessage(), traceId));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ApiError> handleValidation(MethodArgumentNotValidException e, HttpServletRequest req) {
        String msg = e.getBindingResult().getFieldErrors().stream()
                .map(f -> f.getField() + " " + f.getDefaultMessage())
                .reduce((a, b) -> a + "; " + b).orElse("参数校验失败");
        return ResponseEntity.status(400).body(new ApiError("INVALID_REQUEST", msg, traceId(req)));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleOther(Exception e, HttpServletRequest req) {
        String traceId = traceId(req);
        log.error("unhandled error {} {} ({})", req.getMethod(), req.getRequestURI(), traceId, e);
        return ResponseEntity.status(500).body(new ApiError("INTERNAL_ERROR", "服务器内部错误", traceId));
    }

    private String traceId(HttpServletRequest req) {
        Object t = req.getAttribute(TraceIdFilter.ATTR);
        return t != null ? t.toString() : UUID.randomUUID().toString().replace("-", "");
    }

    public record ApiError(String code, String message, String traceId) {}
}
