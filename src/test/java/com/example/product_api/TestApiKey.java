package com.example.product_api;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.example.product_api.common.security.ApiKeyInterceptor;

// 통합 테스트가 쓰기 요청에 붙이는 키. src/test/resources/application.properties의 app.api-key와 같아야 한다
public final class TestApiKey {

    public static final String VALUE = "test-app-key";

    private TestApiKey() {
    }

    // MockMvc의 모든 요청에 X-API-Key 헤더를 기본으로 붙인다
    public static MockHttpServletRequestBuilder defaultRequest() {
        return get("/").header(ApiKeyInterceptor.HEADER, VALUE);
    }
}
