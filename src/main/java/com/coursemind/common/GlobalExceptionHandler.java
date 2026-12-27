package com.coursemind.common;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;

/**
 * 全局异常处理：把业务异常翻译成统一的 ApiError 与 HTTP 状态码。
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<ApiError> handleBusiness(BusinessException e) {
        HttpStatus status = statusOf(e.code());
        return ResponseEntity.status(status)
                .body(new ApiError(e.code().name(), e.getMessage(), e.hint(), requestId()));
    }

    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiError> handleTooLarge(MaxUploadSizeExceededException e) {
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE)
                .body(new ApiError(ErrorCode.REQUEST_TOO_LARGE.name(),
                        "上传文件超过大小限制", "单文件不超过 50MB，单次不超过 200MB", requestId()));
    }

    @ExceptionHandler({MissingServletRequestPartException.class, MissingServletRequestParameterException.class})
    public ResponseEntity<ApiError> handleMissingPart(Exception e) {
        return ResponseEntity.badRequest()
                .body(new ApiError(ErrorCode.NO_FILES.name(), "请求缺少文件字段", "请使用 files 字段上传", requestId()));
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiError> handleUnreadable(HttpMessageNotReadableException e) {
        return ResponseEntity.badRequest()
                .body(new ApiError(ErrorCode.INVALID_REQUEST.name(),
                        "请求体不是合法的 JSON", "请检查 Content-Type 与 JSON 格式", requestId()));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiError> handleUnexpected(Exception e) {
        log.error("未处理异常", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ApiError(ErrorCode.INTERNAL_ERROR.name(),
                        "服务内部错误", "请查看后端日志", requestId()));
    }

    private String requestId() {
        return MDC.get(RequestIdFilter.MDC_KEY);
    }

    private HttpStatus statusOf(ErrorCode code) {
        return switch (code) {
            case QUESTION_EMPTY, QUESTION_TOO_LONG, NO_FILES, INVALID_REQUEST -> HttpStatus.BAD_REQUEST;
            case UNSUPPORTED_FILE_TYPE -> HttpStatus.UNSUPPORTED_MEDIA_TYPE;
            case REQUEST_TOO_LARGE -> HttpStatus.PAYLOAD_TOO_LARGE;
            case DOCUMENT_NOT_FOUND -> HttpStatus.NOT_FOUND;
            case DOCUMENT_PROCESSING, REINDEX_RUNNING -> HttpStatus.CONFLICT;
            case DOCUMENT_PARSE_FAILED, DOCUMENT_EMPTY -> HttpStatus.UNPROCESSABLE_ENTITY;
            case OLLAMA_UNAVAILABLE, MODEL_NOT_READY -> HttpStatus.SERVICE_UNAVAILABLE;
            case MODEL_TIMEOUT -> HttpStatus.GATEWAY_TIMEOUT;
            case EXTERNAL_AI_FAILED -> HttpStatus.BAD_GATEWAY;
            default -> HttpStatus.INTERNAL_SERVER_ERROR;
        };
    }
}
