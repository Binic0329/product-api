package com.example.product_api.common.error;

// 서비스 계층이 던지는 예외. HTTP 상태 코드는 ErrorCode가 알고 있고, 응답 변환은 GlobalExceptionHandler가 맡는다
// 예외 메시지(detail)는 서버 로그용이고 응답에는 ErrorCode의 메시지만 나간다
public class BusinessException extends RuntimeException {

    private final ErrorCode errorCode;

    public BusinessException(ErrorCode errorCode) {
        this(errorCode, errorCode.getMessage());
    }

    public BusinessException(ErrorCode errorCode, String detail) {
        super(detail);
        this.errorCode = errorCode;
    }

    public ErrorCode getErrorCode() {
        return errorCode;
    }
}
