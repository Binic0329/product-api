package com.example.product_api.common.error;

import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import com.example.product_api.product.ProductController;
import com.example.product_api.product.ProductNotFoundException;
import com.example.product_api.product.ProductService;

class GlobalExceptionHandlerTest {

    private ProductService productService;
    private MockMvc mockMvc;

    // 500 처리를 확인하기 위한 테스트 전용 컨트롤러
    @RestController
    static class FailingController {
        @GetMapping("/test/fail")
        public String fail() {
            throw new IllegalStateException("secret internal detail");
        }

        // 도메인 예외가 ErrorCode대로 응답되는지 확인하기 위한 엔드포인트
        @GetMapping("/test/business/{code}")
        public String business(@PathVariable ErrorCode code) {
            throw new BusinessException(code, "secret detail for logs");
        }
    }

    @BeforeEach
    void setUp() {
        productService = mock(ProductService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new ProductController(productService), new FailingController())
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
    }

    @Test
    void validationErrorReturnsFieldMessage() throws Exception {
        mockMvc.perform(post("/products")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"   \",\"price\":50000}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.message").value("name must not be blank"));
    }

    // 쿼리 파라미터 타입 변환 실패: 필드명만 알려 주고 Spring 내부 문구(클래스명 등)는 숨긴다
    @Test
    void typeMismatchOfQueryParameterReturnsFixedMessage() throws Exception {
        mockMvc.perform(get("/products").param("minPrice", "abc"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.message").value("minPrice must be a valid integer"));

        // Integer 범위를 넘는 값도 같은 메시지
        mockMvc.perform(get("/products").param("maxPrice", "99999999999"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value("maxPrice must be a valid integer"));

        // 변환 실패와 다른 검증 실패가 함께 있어도 정렬해서 연결한다
        mockMvc.perform(get("/products").param("minPrice", "abc").param("sort", "x"))
            .andExpect(jsonPath("$.message").value(
                "minPrice must be a valid integer, sort must be one of: id, name, price"));
    }

    @Test
    void multipleValidationErrorsAreJoined() throws Exception {
        mockMvc.perform(post("/products")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"id\":5,\"name\":\"\",\"price\":-1}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.message").value(
                "id must not be provided, "
                    + "name must not be blank, "
                    + "price must be greater than or equal to 0"));
    }

    @Test
    void malformedJsonReturnsBadRequestWithoutInternalDetails() throws Exception {
        mockMvc.perform(post("/products")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.message").value("Malformed JSON request or missing required field"))
            .andExpect(content().string(not(containsString("jackson"))));
    }

    @Test
    void invalidPathIdReturnsBadRequest() throws Exception {
        mockMvc.perform(get("/products/abc"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void notFoundReturnsJson() throws Exception {
        when(productService.findById(999L))
            .thenThrow(new ProductNotFoundException(999L));

        mockMvc.perform(get("/products/999"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.status").value(404))
            .andExpect(jsonPath("$.message").value("Product not found"));
    }

    // 모든 ErrorCode가 정해진 상태 코드와 메시지로 나가고, 로그용 상세 메시지는 응답에 섞이지 않는다
    @ParameterizedTest
    @EnumSource(ErrorCode.class)
    void businessExceptionUsesErrorCode(ErrorCode code) throws Exception {
        mockMvc.perform(get("/test/business/" + code.name()))
            .andExpect(status().is(code.getStatus().value()))
            .andExpect(jsonPath("$.status").value(code.getStatus().value()))
            .andExpect(jsonPath("$.message").value(code.getMessage()))
            .andExpect(content().string(not(containsString("secret detail"))))
            .andExpect(content().string(not(containsString("BusinessException"))));
    }

    @Test
    void notFoundDetailStaysOutOfResponse() throws Exception {
        when(productService.findById(999L)).thenThrow(new ProductNotFoundException(999L));

        mockMvc.perform(get("/products/999"))
            .andExpect(jsonPath("$.message").value("Product not found"))
            .andExpect(content().string(not(containsString("id=999"))));
    }

    @Test
    void unexpectedErrorHidesInternalDetails() throws Exception {
        mockMvc.perform(get("/test/fail"))
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.status").value(500))
            .andExpect(jsonPath("$.message").value("Internal server error"))
            .andExpect(content().string(not(containsString("secret internal detail"))))
            .andExpect(content().string(not(containsString("IllegalStateException"))));
    }
}
