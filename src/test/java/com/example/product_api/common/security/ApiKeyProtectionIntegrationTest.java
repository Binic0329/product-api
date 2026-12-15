package com.example.product_api.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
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

import com.example.product_api.TestApiKey;
import com.example.product_api.TestcontainersConfiguration;
import com.example.product_api.product.Product;
import com.example.product_api.product.ProductRepository;

// 쓰기 요청(POST·PUT·DELETE)과 AI 호출이 X-API-Key 없이는 막히고, 조회(GET)는 열려 있는지 검증한다 (Story 14)
// 다른 통합 테스트와 달리 기본 헤더를 붙이지 않은 MockMvc를 쓴다
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class ApiKeyProtectionIntegrationTest {

    private static final String BODY = "{\"name\":\"Keyboard\",\"price\":50000}";

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private ProductRepository productRepository;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();
        productRepository.deleteAll();   // 테스트용 MySQL 컨테이너만 비운다
    }

    @Test
    void postWithoutKeyReturns401AndDoesNotSave() throws Exception {
        mockMvc.perform(post("/products").contentType(MediaType.APPLICATION_JSON).content(BODY))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.status").value(401))
            .andExpect(jsonPath("$.message").value("Invalid or missing API key"));

        assertThat(productRepository.count()).isZero();
    }

    @Test
    void wrongKeyIsRejectedEvenIfItIsAPrefixOfTheRealKey() throws Exception {
        // 앞부분만 맞아도, 길이가 달라도 통과하면 안 된다
        for (String wrongKey : new String[] {"wrong", "test-app-ke", "test-app-key-extra", "TEST-APP-KEY", ""}) {
            mockMvc.perform(post("/products")
                    .header(ApiKeyInterceptor.HEADER, wrongKey)
                    .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid or missing API key"));
        }

        assertThat(productRepository.count()).isZero();
    }

    @Test
    void postWithCorrectKeyReturns201AndSaves() throws Exception {
        mockMvc.perform(post("/products")
                .header(ApiKeyInterceptor.HEADER, TestApiKey.VALUE)
                .contentType(MediaType.APPLICATION_JSON).content(BODY))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.name").value("Keyboard"));

        assertThat(productRepository.count()).isEqualTo(1);
    }

    @Test
    void putWithoutKeyReturns401AndKeepsProduct() throws Exception {
        Long id = productRepository.save(new Product("Keyboard", 50000)).getId();

        mockMvc.perform(put("/products/" + id)
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Changed\",\"price\":1}"))
            .andExpect(status().isUnauthorized());

        Product saved = productRepository.findById(id).orElseThrow();
        assertThat(saved.getName()).isEqualTo("Keyboard");
        assertThat(saved.getPrice()).isEqualTo(50000);
    }

    @Test
    void deleteWithoutKeyReturns401AndKeepsProduct() throws Exception {
        Long id = productRepository.save(new Product("Keyboard", 50000)).getId();

        mockMvc.perform(delete("/products/" + id))
            .andExpect(status().isUnauthorized());

        assertThat(productRepository.findById(id)).isPresent();
    }

    // 키 검사가 먼저이므로, 없는 상품이어도 키가 없으면 404가 아니라 401이다 (상품 존재 여부를 알려주지 않는다)
    @Test
    void deleteMissingProductWithoutKeyReturns401NotNotFound() throws Exception {
        mockMvc.perform(delete("/products/999999"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.message").value("Invalid or missing API key"));
    }

    @Test
    void generateDescriptionWithoutKeyReturns401() throws Exception {
        Long id = productRepository.save(new Product("Keyboard", 50000)).getId();

        mockMvc.perform(post("/products/" + id + "/generate-description"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.message").value("Invalid or missing API key"));
    }

    @Test
    void saveDescriptionWithoutKeyReturns401AndKeepsDescriptionNull() throws Exception {
        Long id = productRepository.save(new Product("Keyboard", 50000)).getId();

        mockMvc.perform(put("/products/" + id + "/description")
                .contentType(MediaType.APPLICATION_JSON).content("{\"description\":\"hacked\"}"))
            .andExpect(status().isUnauthorized());

        assertThat(productRepository.findById(id).orElseThrow().getDescription()).isNull();
    }

    @Test
    void readOnlyRequestsStayOpenWithoutKey() throws Exception {
        Long id = productRepository.save(new Product("Keyboard", 50000)).getId();

        mockMvc.perform(get("/products")).andExpect(status().isOk());
        mockMvc.perform(get("/products/" + id)).andExpect(status().isOk());
        mockMvc.perform(get("/products/999999")).andExpect(status().isNotFound());
    }
}
