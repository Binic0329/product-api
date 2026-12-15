package com.example.product_api.ai;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.example.product_api.TestApiKey;
import com.example.product_api.TestcontainersConfiguration;
import com.example.product_api.product.Product;
import com.example.product_api.product.ProductRepository;

// 앱 전체를 띄워, 설정한 한도를 넘으면 429가 나가는지 확인한다
@SpringBootTest(properties = "ai.rate-limit.max-requests-per-minute=2")
@Import({AiRateLimitIntegrationTest.FixedClockConfig.class, TestcontainersConfiguration.class})
class AiRateLimitIntegrationTest {

    // 실행 중에 분이 바뀌어 카운터가 초기화되지 않도록 시간을 고정한다
    @TestConfiguration
    static class FixedClockConfig {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(Instant.parse("2026-01-01T00:00:00Z"), ZoneOffset.UTC);
        }
    }

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private ProductRepository productRepository;

    @Test
    void thirdCallIsRejectedAndMissingProductDoesNotUseLimit() throws Exception {
        MockMvc mockMvc = MockMvcBuilders.webAppContextSetup(context).defaultRequest(TestApiKey.defaultRequest()).build();
        productRepository.deleteAll();   // 테스트용 MySQL 컨테이너만 비운다
        String url = "/products/" + productRepository.save(new Product("Keyboard", 50000)).getId()
            + "/generate-description";

        mockMvc.perform(post("/products/999999/generate-description")).andExpect(status().isNotFound());
        mockMvc.perform(post(url)).andExpect(status().isOk());
        mockMvc.perform(post(url)).andExpect(status().isOk());

        mockMvc.perform(post(url))
            .andExpect(status().isTooManyRequests())
            .andExpect(jsonPath("$.status").value(429))
            .andExpect(jsonPath("$.message").value("AI request limit exceeded"));
        // 한도를 다 써도 없는 상품은 404
        mockMvc.perform(post("/products/999999/generate-description")).andExpect(status().isNotFound());
    }
}
