package com.example.product_api.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.example.product_api.common.error.GlobalExceptionHandler;

class ProductControllerTest {

    private ProductService productService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        // 가짜 Service를 넣어 Controller의 HTTP 처리(검증, 상태 코드)만 검증한다
        productService = mock(ProductService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new ProductController(productService))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
    }

    @Test
    void getProductsReturnsList() throws Exception {
        when(productService.findAll(any(ProductSearchCondition.class))).thenReturn(List.of(product(1L, "Keyboard", 50000)));

        mockMvc.perform(get("/products"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.length()").value(1))
            .andExpect(jsonPath("$[0].name").value("Keyboard"));
    }

    // 파라미터가 없으면 기본값(id 오름차순, 조건 없음)이 Service로 간다
    @Test
    void getProductsWithoutParametersUsesDefaults() throws Exception {
        when(productService.findAll(any(ProductSearchCondition.class))).thenReturn(List.of());

        mockMvc.perform(get("/products")).andExpect(status().isOk());

        ArgumentCaptor<ProductSearchCondition> captor = ArgumentCaptor.forClass(ProductSearchCondition.class);
        verify(productService).findAll(captor.capture());
        ProductSearchCondition condition = captor.getValue();
        assertThat(condition.getQ()).isNull();
        assertThat(condition.getMinPrice()).isNull();
        assertThat(condition.getMaxPrice()).isNull();
        assertThat(condition.getSort()).isEqualTo("id");
        assertThat(condition.getOrder()).isEqualTo("asc");
    }

    @Test
    void getProductsPassesSearchParametersToService() throws Exception {
        when(productService.findAll(any(ProductSearchCondition.class))).thenReturn(List.of());

        mockMvc.perform(get("/products")
                .param("q", "key").param("minPrice", "1000").param("maxPrice", "5000")
                .param("sort", "price").param("order", "desc"))
            .andExpect(status().isOk());

        ArgumentCaptor<ProductSearchCondition> captor = ArgumentCaptor.forClass(ProductSearchCondition.class);
        verify(productService).findAll(captor.capture());
        ProductSearchCondition condition = captor.getValue();
        assertThat(condition.getQ()).isEqualTo("key");
        assertThat(condition.getMinPrice()).isEqualTo(1000);
        assertThat(condition.getMaxPrice()).isEqualTo(5000);
        assertThat(condition.getSort()).isEqualTo("price");
        assertThat(condition.getOrder()).isEqualTo("desc");
    }

    @Test
    void getProductsAcceptsEqualMinAndMaxPriceAndZero() throws Exception {
        when(productService.findAll(any(ProductSearchCondition.class))).thenReturn(List.of());

        mockMvc.perform(get("/products").param("minPrice", "0").param("maxPrice", "0"))
            .andExpect(status().isOk());
        mockMvc.perform(get("/products").param("minPrice", "500").param("maxPrice", "500"))
            .andExpect(status().isOk());
    }

    @Test
    void getProductsAcceptsUpperCaseOrder() throws Exception {
        when(productService.findAll(any(ProductSearchCondition.class))).thenReturn(List.of());

        mockMvc.perform(get("/products").param("order", "DESC")).andExpect(status().isOk());
    }

    @Test
    void getProductsAllowsQWith255ButRejects256Characters() throws Exception {
        when(productService.findAll(any(ProductSearchCondition.class))).thenReturn(List.of());

        mockMvc.perform(get("/products").param("q", "a".repeat(255))).andExpect(status().isOk());

        mockMvc.perform(get("/products").param("q", "a".repeat(256)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.message").value("q must be at most 255 characters"));
    }

    @Test
    void getProductsRejectsInvalidSearchParameters() throws Exception {
        String[][] cases = {
            {"sort", "description", "sort must be one of: id, name, price"},
            {"sort", "", "sort must be one of: id, name, price"},
            {"order", "up", "order must be asc or desc"},
            {"minPrice", "-1", "minPrice must be greater than or equal to 0"},
            {"maxPrice", "-1", "maxPrice must be greater than or equal to 0"},
        };
        for (String[] c : cases) {
            mockMvc.perform(get("/products").param(c[0], c[1]))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value(c[2]));
        }

        // 잘못된 요청은 Service(DB)까지 가지 않는다
        verifyNoInteractions(productService);
    }

    @Test
    void getProductsRejectsMinPriceGreaterThanMaxPrice() throws Exception {
        mockMvc.perform(get("/products").param("minPrice", "2000").param("maxPrice", "1999"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("maxPrice must be greater than or equal to minPrice"));

        verifyNoInteractions(productService);
    }

    // 숫자가 아닌 가격: 400이어야 하고, Spring 내부 변환 오류 문구가 응답에 나오면 안 된다
    @Test
    void getProductsRejectsNonNumericPriceWithoutLeakingInternals() throws Exception {
        mockMvc.perform(get("/products").param("minPrice", "abc"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(content().string(org.hamcrest.Matchers.not(containsString("Failed to convert"))))
            .andExpect(content().string(org.hamcrest.Matchers.not(containsString("java.lang"))));

        verifyNoInteractions(productService);
    }

    @Test
    void getProductReturnsProduct() throws Exception {
        when(productService.findById(1L)).thenReturn(product(1L, "Keyboard", 50000));

        mockMvc.perform(get("/products/1"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(1))
            .andExpect(jsonPath("$.name").value("Keyboard"))
            .andExpect(jsonPath("$.price").value(50000));
    }

    @Test
    void createProductReturnsSavedProductWithGeneratedId() throws Exception {
        when(productService.create(any(ProductRequest.class))).thenReturn(product(1L, "Keyboard", 50000));

        mockMvc.perform(post("/products")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Keyboard\",\"price\":50000}"))
            .andExpect(status().isCreated())
            .andExpect(jsonPath("$.id").value(1))
            .andExpect(jsonPath("$.name").value("Keyboard"));
    }

    @Test
    void createProductRejectsBodyWithId() throws Exception {
        mockMvc.perform(post("/products")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"id\":5,\"name\":\"Keyboard\",\"price\":50000}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("id must not be provided"));

        verifyNoInteractions(productService);
    }

    @Test
    void createProductReturnsBadRequestForInvalidInput() throws Exception {
        String[] invalidBodies = {
            "{\"price\":50000}",                         // name 누락
            "{\"name\":\"\",\"price\":50000}",           // name 빈 문자열
            "{\"name\":\"   \",\"price\":50000}",        // name 공백만
            "{\"name\":\"Keyboard\",\"price\":-1}",      // price < 0
            "{\"name\":\"Keyboard\"}"                    // price 누락
        };

        for (String body : invalidBodies) {
            mockMvc.perform(post("/products")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
                .andExpect(status().isBadRequest());
        }

        // 잘못된 요청은 Service까지 가지 않으므로 아무것도 저장되지 않는다
        verifyNoInteractions(productService);
    }

    @Test
    void createProductAllowsZeroPrice() throws Exception {
        when(productService.create(any(ProductRequest.class))).thenReturn(product(1L, "Free Sticker", 0));

        mockMvc.perform(post("/products")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Free Sticker\",\"price\":0}"))
            .andExpect(status().isCreated());
    }

    @Test
    void createProductAllowsNameWith255Characters() throws Exception {
        String name = "a".repeat(255);
        when(productService.create(any(ProductRequest.class))).thenReturn(product(1L, name, 1000));

        mockMvc.perform(post("/products")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + name + "\",\"price\":1000}"))
            .andExpect(status().isCreated());
    }

    @Test
    void createProductRejectsNameWith256Characters() throws Exception {
        mockMvc.perform(post("/products")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"" + "a".repeat(256) + "\",\"price\":1000}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.message").value("name must be at most 255 characters"));

        // 검증에서 막히므로 Service(DB)까지 가지 않는다
        verifyNoInteractions(productService);
    }

    @Test
    void updateProductSucceedsWithValidInput() throws Exception {
        when(productService.update(eq(1L), any(ProductRequest.class)))
            .thenReturn(product(1L, "New Keyboard", 55000));

        mockMvc.perform(put("/products/1")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"New Keyboard\",\"price\":55000}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(1))
            .andExpect(jsonPath("$.name").value("New Keyboard"))
            .andExpect(jsonPath("$.price").value(55000));
    }

    @Test
    void updateProductReturnsBadRequestForInvalidInput() throws Exception {
        String[] invalidBodies = {
            "{\"name\":\"   \",\"price\":55000}",                // name 공백만
            "{\"price\":55000}",                                 // name 누락
            "{\"name\":\"New Keyboard\",\"price\":-1}",          // price < 0
            "{\"name\":\"New Keyboard\"}",                       // price 누락
            "{\"id\":1,\"name\":\"New Keyboard\",\"price\":55000}", // id 포함
            "{\"name\":\"" + "a".repeat(256) + "\",\"price\":55000}"   // name 256자
        };

        for (String body : invalidBodies) {
            mockMvc.perform(put("/products/1")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
                .andExpect(status().isBadRequest());
        }

        // 잘못된 요청은 Service까지 가지 않으므로 기존 상품이 바뀌지 않는다
        verifyNoInteractions(productService);
    }

    @Test
    void updateProductReturnsNotFoundWhenProductDoesNotExist() throws Exception {
        when(productService.update(eq(99L), any(ProductRequest.class)))
            .thenThrow(new ProductNotFoundException(99L));

        mockMvc.perform(put("/products/99")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Ghost\",\"price\":1000}"))
            .andExpect(status().isNotFound());
    }

    @Test
    void deleteProductReturnsNoContent() throws Exception {
        mockMvc.perform(delete("/products/1"))
            .andExpect(status().isNoContent());

        verify(productService).delete(1L);
    }

    @Test
    void deleteProductReturnsNotFoundWhenProductDoesNotExist() throws Exception {
        doThrow(new ProductNotFoundException(99L))
            .when(productService).delete(99L);

        mockMvc.perform(delete("/products/99"))
            .andExpect(status().isNotFound());
    }

    // 응답은 ProductResponse라서 필드 순서가 id, name, price, description, category로 고정된다
    @Test
    void getProductReturnsFieldsInOrderWithDescription() throws Exception {
        Product keyboard = product(1L, "Keyboard", 50000);
        keyboard.changeDescription("타건감이 좋은 키보드입니다.");
        when(productService.findById(1L)).thenReturn(keyboard);

        mockMvc.perform(get("/products/1"))
            .andExpect(status().isOk())
            .andExpect(content().json(
                "{\"id\":1,\"name\":\"Keyboard\",\"price\":50000,\"description\":\"타건감이 좋은 키보드입니다.\",\"category\":null}",
                JsonCompareMode.STRICT))
            .andExpect(content().string(startsWith("{\"id\":1,\"name\":\"Keyboard\",\"price\":50000,\"description\"")));
    }

    // 설명을 아직 저장하지 않은 상품은 description이 null로 나온다
    @Test
    void getProductReturnsNullDescriptionWhenNotSaved() throws Exception {
        when(productService.findById(1L)).thenReturn(product(1L, "Keyboard", 50000));

        mockMvc.perform(get("/products/1"))
            .andExpect(status().isOk())
            .andExpect(content().string(containsString("\"description\":null")));
    }

    @Test
    void updateDescriptionReturnsUpdatedProduct() throws Exception {
        Product keyboard = product(1L, "Keyboard", 50000);
        keyboard.changeDescription("검토한 설명입니다.");
        when(productService.updateDescription(1L, "검토한 설명입니다.")).thenReturn(keyboard);

        mockMvc.perform(put("/products/1/description")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"description\":\"검토한 설명입니다.\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.id").value(1))
            .andExpect(jsonPath("$.name").value("Keyboard"))
            .andExpect(jsonPath("$.price").value(50000))
            .andExpect(jsonPath("$.description").value("검토한 설명입니다."));

        verify(productService).updateDescription(1L, "검토한 설명입니다.");
    }

    @Test
    void updateDescriptionAllows1000Characters() throws Exception {
        String description = "가".repeat(1000);
        Product keyboard = product(1L, "Keyboard", 50000);
        keyboard.changeDescription(description);
        when(productService.updateDescription(1L, description)).thenReturn(keyboard);

        mockMvc.perform(put("/products/1/description")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"description\":\"" + description + "\"}"))
            .andExpect(status().isOk());
    }

    @Test
    void updateDescriptionRejects1001Characters() throws Exception {
        mockMvc.perform(put("/products/1/description")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"description\":\"" + "가".repeat(1001) + "\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.message").value("description must be at most 1000 characters"));

        // 검증에서 막히므로 Service(DB)까지 가지 않는다
        verifyNoInteractions(productService);
    }

    @Test
    void updateDescriptionReturnsBadRequestForInvalidInput() throws Exception {
        String[] invalidBodies = {
            "{}",                          // description 누락
            "{\"description\":null}",      // null
            "{\"description\":\"\"}",      // 빈 문자열
            "{\"description\":\"   \"}",   // 공백만
            "{\"description\":"            // 깨진 JSON
        };

        for (String body : invalidBodies) {
            mockMvc.perform(put("/products/1/description")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
        }

        mockMvc.perform(put("/products/1/description")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"description\":\"   \"}"))
            .andExpect(jsonPath("$.message").value("description must not be blank"));

        // 잘못된 요청은 Service까지 가지 않으므로 저장된 설명이 바뀌지 않는다
        verifyNoInteractions(productService);
    }

    @Test
    void updateDescriptionReturnsNotFoundWhenProductDoesNotExist() throws Exception {
        when(productService.updateDescription(99L, "설명"))
            .thenThrow(new ProductNotFoundException(99L));

        mockMvc.perform(put("/products/99/description")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"description\":\"설명\"}"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.message").value("Product not found"));
    }

    @Test
    void updateDescriptionRejectsNonNumericId() throws Exception {
        mockMvc.perform(put("/products/abc/description")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"description\":\"설명\"}"))
            .andExpect(status().isBadRequest());

        verifyNoInteractions(productService);
    }

    // DB에서 읽어 온 것처럼 id가 채워진 Product를 만든다
    private Product product(Long id, String name, Integer price) {
        Product product = new Product(name, price);
        ReflectionTestUtils.setField(product, "id", id);
        return product;
    }
}
