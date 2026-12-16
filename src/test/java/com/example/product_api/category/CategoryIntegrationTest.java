package com.example.product_api.category;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.nullValue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.example.product_api.TestApiKey;
import com.example.product_api.TestcontainersConfiguration;
import com.example.product_api.product.Product;
import com.example.product_api.product.ProductRepository;

// 카테고리 등록·조회와 상품 지정·해제·필터를 MySQL 컨테이너까지 확인한다
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class CategoryIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private CategoryRepository categoryRepository;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).defaultRequest(TestApiKey.defaultRequest()).build();
        clear();
    }

    // FK 때문에 상품을 먼저 지운다
    @AfterEach
    void clear() {
        productRepository.deleteAll();
        categoryRepository.deleteAll();
    }

    @Test
    void createsAndListsCategoriesInIdOrder() throws Exception {
        createCategory("{\"name\":\"전자기기\"}").andExpect(status().isCreated()).andExpect(jsonPath("$.name").value("전자기기"));
        createCategory("{\"name\":\"" + "가".repeat(50) + "\"}").andExpect(status().isCreated());

        mockMvc.perform(get("/categories"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(2))
            .andExpect(jsonPath("$[0].name").value("전자기기"));
    }

    @Test
    void rejectsInvalidOrDuplicateCategory() throws Exception {
        categoryRepository.save(new Category("Food"));

        createCategory("{\"name\":\"  \"}").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("name must not be blank"));
        createCategory("{\"name\":\"" + "a".repeat(51) + "\"}").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("name must be at most 50 characters"));
        createCategory("{\"id\":1,\"name\":\"x\"}").andExpect(status().isBadRequest());
        // DB 정렬 규칙상 대소문자만 다른 이름도 중복이다
        createCategory("{\"name\":\"food\"}").andExpect(status().isConflict())
            .andExpect(jsonPath("$.message").value("Category name already exists"));

        assertThat(categoryRepository.count()).isEqualTo(1);
    }

    @Test
    void assignsKeepsAndRemovesCategory() throws Exception {
        Long categoryId = categoryRepository.save(new Category("전자기기")).getId();
        Long id = productRepository.save(new Product("Keyboard", 50000)).getId();
        productRepository.save(new Product("Apple", 1000));

        assignCategory(id, "{\"categoryId\":" + categoryId + "}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.category.name").value("전자기기"));

        // 이름·가격 수정과 설명 저장은 카테고리를 유지하고, 응답에도 담긴다
        mockMvc.perform(put("/products/" + id).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Keyboard 2\",\"price\":60000}"))
            .andExpect(jsonPath("$.category.id").value(categoryId));
        mockMvc.perform(put("/products/" + id + "/description").contentType(MediaType.APPLICATION_JSON)
                .content("{\"description\":\"설명\"}"))
            .andExpect(jsonPath("$.category.id").value(categoryId));
        mockMvc.perform(get("/products/" + id))
            .andExpect(jsonPath("$.category.name").value("전자기기"));

        mockMvc.perform(get("/products"))
            .andExpect(jsonPath("$.length()").value(2))
            .andExpect(jsonPath("$[0].category.name").value("전자기기"))
            .andExpect(jsonPath("$[1].category").value(nullValue()));
        mockMvc.perform(get("/products?categoryId=" + categoryId))
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].id").value(id));
        mockMvc.perform(get("/products?categoryId=999999"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(0));

        assignCategory(id, "{\"categoryId\":null}")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.category").value(nullValue()));
        assertThat(productRepository.findById(id).orElseThrow().getCategory()).isNull();
    }

    @Test
    void rejectsBadCategoryAssignmentWithoutChangingProduct() throws Exception {
        Long categoryId = categoryRepository.save(new Category("전자기기")).getId();
        Long id = productRepository.save(new Product("Keyboard", 50000)).getId();
        assignCategory(id, "{\"categoryId\":" + categoryId + "}").andExpect(status().isOk());

        assignCategory(id, "{}").andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("categoryId must be provided"));
        assignCategory(id, "{\"categoryId\":999999}").andExpect(status().isNotFound())
            .andExpect(jsonPath("$.message").value("Category not found"));
        assignCategory(999999L, "{\"categoryId\":null}").andExpect(status().isNotFound())
            .andExpect(jsonPath("$.message").value("Product not found"));
        mockMvc.perform(get("/products?categoryId=abc")).andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("categoryId must be a valid integer"));

        assertThat(productRepository.findById(id).orElseThrow().getCategory().getId()).isEqualTo(categoryId);
    }

    @Test
    void writingRequiresApiKey() throws Exception {
        MockMvc anonymous = MockMvcBuilders.webAppContextSetup(context).build();

        anonymous.perform(post("/categories").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"x\"}"))
            .andExpect(status().isUnauthorized());
        anonymous.perform(put("/products/1/category").contentType(MediaType.APPLICATION_JSON).content("{\"categoryId\":null}"))
            .andExpect(status().isUnauthorized());
        anonymous.perform(get("/categories")).andExpect(status().isOk());

        assertThat(categoryRepository.count()).isZero();
    }

    private ResultActions createCategory(String body) throws Exception {
        return mockMvc.perform(post("/categories").contentType(MediaType.APPLICATION_JSON).content(body));
    }

    private ResultActions assignCategory(Long productId, String body) throws Exception {
        return mockMvc.perform(put("/products/" + productId + "/category")
            .contentType(MediaType.APPLICATION_JSON).content(body));
    }
}
