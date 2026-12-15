package com.example.product_api.common.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import com.example.product_api.common.error.BusinessException;
import com.example.product_api.common.error.ErrorCode;

// 쓰기 요청(POST·PUT·DELETE 등)과 AI 호출에 X-API-Key 헤더를 요구한다 (Story 14)
// GET·HEAD·OPTIONS는 열어 둔다. AI 호출(generate-description)은 POST라서 따로 경로를 나열하지 않아도 함께 막힌다
@Component
public class ApiKeyInterceptor implements HandlerInterceptor, WebMvcConfigurer {

    public static final String HEADER = "X-API-Key";

    private static final Set<String> OPEN_METHODS = Set.of("GET", "HEAD", "OPTIONS");

    private final byte[] expectedKey;

    public ApiKeyInterceptor(@Value("${app.api-key:}") String apiKey) {
        // 키가 없으면 서버 시작 단계에서 바로 실패시킨다 (배포 때 설정을 빼먹어도 무방비로 열리지 않게). 키 값은 메시지에 넣지 않음
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("API_KEY is not set");
        }
        this.expectedKey = apiKey.getBytes(StandardCharsets.UTF_8);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(this);
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (OPEN_METHODS.contains(request.getMethod())) {
            return true;
        }
        String given = request.getHeader(HEADER);
        // 일치하는 앞부분 길이로 시간 차이가 나지 않도록 MessageDigest.isEqual로 비교한다
        if (given == null || !MessageDigest.isEqual(given.getBytes(StandardCharsets.UTF_8), expectedKey)) {
            // 던진 예외는 GlobalExceptionHandler를 거쳐 {status, message} 형식으로 나간다
            throw new BusinessException(ErrorCode.INVALID_API_KEY);
        }
        return true;
    }
}
