package com.example.product_api.common.error;

import org.springframework.http.HttpStatus;

// 서비스가 던지는 오류의 상태 코드와 응답 메시지를 한곳에서 관리한다
// 메시지는 API 계약이라서 바꾸면 클라이언트와 테스트가 함께 바뀐다
public enum ErrorCode {

    INVALID_API_KEY(HttpStatus.UNAUTHORIZED, "Invalid or missing API key"),
    PRODUCT_NOT_FOUND(HttpStatus.NOT_FOUND, "Product not found"),
    CATEGORY_NOT_FOUND(HttpStatus.NOT_FOUND, "Category not found"),
    CATEGORY_DUPLICATE(HttpStatus.CONFLICT, "Category name already exists"),
    AI_RATE_LIMIT_EXCEEDED(HttpStatus.TOO_MANY_REQUESTS, "AI request limit exceeded"),
    AI_SERVICE_ERROR(HttpStatus.BAD_GATEWAY, "AI service error"),
    AI_SERVICE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "AI service unavailable"),
    AI_SERVICE_TIMEOUT(HttpStatus.GATEWAY_TIMEOUT, "AI service timeout");

    private final HttpStatus status;
    private final String message;

    ErrorCode(HttpStatus status, String message) {
        this.status = status;
        this.message = message;
    }

    public HttpStatus getStatus() {
        return status;
    }

    public String getMessage() {
        return message;
    }
}
