package com.example.product_api;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.forwardedUrl;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

// 테스터용 읽기 전용 화면(static/index.html)이 키 없이 열리고, 기존 GET /products API를 쓰는지 검증한다 (Story 15)
// 화면의 JavaScript 동작은 브라우저에서 직접 확인한다
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class WebViewIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();   // 테스터처럼 키 없이 요청
    }

    @Test
    void rootShowsIndexPageWithoutKey() throws Exception {
        mockMvc.perform(get("/"))
            .andExpect(status().isOk())
            .andExpect(forwardedUrl("index.html"));
    }

    @Test
    void indexPageIsReadOnlyViewOfProductsApi() throws Exception {
        mockMvc.perform(get("/index.html"))
            .andExpect(status().isOk())
            .andExpect(content().contentTypeCompatibleWith(MediaType.TEXT_HTML))
            .andExpect(content().string(containsString("fetch('/products')")))
            // AI가 만든 설명을 HTML로 해석하지 않도록 textContent만 쓴다 (XSS 방지)
            .andExpect(content().string(not(containsString("innerHTML"))))
            // 읽기 전용: 키를 다루거나 쓰기 요청을 보내지 않는다
            .andExpect(content().string(not(containsString("X-API-Key"))))
            .andExpect(content().string(not(containsString("method:"))));
    }

    @Test
    void koreanTextWrapsAtWordBoundaries() throws Exception {
        // 테스터 피드백: 휴대폰에서 "움직 / 이며"처럼 단어 중간에서 줄이 바뀌어 읽기 불편했다
        mockMvc.perform(get("/index.html"))
            .andExpect(content().string(containsString("word-break: keep-all")));
    }
}
