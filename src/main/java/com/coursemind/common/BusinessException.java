package com.coursemind.common;

/**
 * 业务异常：携带错误码与给用户看的提示。
 */
public class BusinessException extends RuntimeException {

    private final ErrorCode code;
    private final String hint;

    public BusinessException(ErrorCode code, String message) {
        this(code, message, (String) null);
    }

    public BusinessException(ErrorCode code, String message, String hint) {
        super(message);
        this.code = code;
        this.hint = hint;
    }

    public BusinessException(ErrorCode code, String message, Throwable cause) {
        super(message, cause);
        this.code = code;
        this.hint = null;
    }

    public ErrorCode code() {
        return code;
    }

    public String hint() {
        return hint;
    }
}
