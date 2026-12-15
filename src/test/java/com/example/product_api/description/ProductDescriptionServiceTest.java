package com.example.product_api.description;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.util.ReflectionTestUtils;

import com.example.product_api.ai.AiClientException;
import com.example.product_api.ai.AiDescriptionClient;
import com.example.product_api.ai.AiRateLimiter;
import com.example.product_api.ai.AiTimeoutException;
import com.example.product_api.ai.AiUnavailableException;
import com.example.product_api.common.error.BusinessException;
import com.example.product_api.common.error.ErrorCode;
import com.example.product_api.product.Product;
import com.example.product_api.product.ProductNotFoundException;
import com.example.product_api.product.ProductService;

@ExtendWith(OutputCaptureExtension.class)
class ProductDescriptionServiceTest {

    private ProductService productService;
    private AiDescriptionClient aiDescriptionClient;
    private AiRateLimiter aiRateLimiter;
    private ProductDescriptionService productDescriptionService;

    @BeforeEach
    void setUp() {
        // 가짜 ProductService와 가짜 AI를 넣어, 실제 DB나 AI 호출 없이 Service 규칙만 검증한다
        productService = mock(ProductService.class);
        aiDescriptionClient = mock(AiDescriptionClient.class);
        aiRateLimiter = mock(AiRateLimiter.class);
        when(aiRateLimiter.tryAcquire()).thenReturn(true);
        productDescriptionService =
            new ProductDescriptionService(productService, aiDescriptionClient, aiRateLimiter);
    }

    @Test
    void generateReturnsDescriptionFromAi() {
        when(productService.findById(1L)).thenReturn(product(1L, "Keyboard", 50000));
        when(aiDescriptionClient.generate("Keyboard", 50000)).thenReturn("좋은 키보드입니다.");

        ProductDescriptionResponse response = productDescriptionService.generate(1L);

        assertThat(response.productId()).isEqualTo(1L);
        assertThat(response.description()).isEqualTo("좋은 키보드입니다.");
        verify(aiDescriptionClient).generate("Keyboard", 50000);
    }

    // 없는 상품이면 AI를 호출하지 않는다 (불필요한 비용 방지)
    @Test
    void generateThrowsNotFoundWithoutCallingAi() {
        when(productService.findById(99L))
            .thenThrow(new ProductNotFoundException(99L));

        assertThatThrownBy(() -> productDescriptionService.generate(99L))
            .satisfies(ex -> assertErrorCode(ex, ErrorCode.PRODUCT_NOT_FOUND));
        verifyNoInteractions(aiDescriptionClient, aiRateLimiter);   // 없는 상품은 한도도 쓰지 않는다
    }

    @Test
    void exceededLimitReturnsTooManyRequestsWithoutCallingAi() {
        when(productService.findById(1L)).thenReturn(product(1L, "Keyboard", 50000));
        when(aiRateLimiter.tryAcquire()).thenReturn(false);

        assertThatThrownBy(() -> productDescriptionService.generate(1L))
            .satisfies(ex -> assertErrorCode(ex, ErrorCode.AI_RATE_LIMIT_EXCEEDED));
        verifyNoInteractions(aiDescriptionClient);
    }

    // AI 호출이 실패해도 요청은 나갔으므로 1회로 센다
    @Test
    void failedAiCallStillUsesLimit() {
        when(productService.findById(1L)).thenReturn(product(1L, "Keyboard", 50000));
        when(aiDescriptionClient.generate("Keyboard", 50000)).thenThrow(new AiClientException("boom"));

        assertThatThrownBy(() -> productDescriptionService.generate(1L))
            .isInstanceOf(BusinessException.class);
        verify(aiRateLimiter).tryAcquire();
    }

    // 사용량 로그에는 결과와 걸린 시간만 남고, 설명 본문은 남지 않는다
    @ParameterizedTest
    @MethodSource("aiOutcomes")
    void logsUsageForEveryAiCall(RuntimeException failure, String outcome, CapturedOutput output) {
        when(productService.findById(1L)).thenReturn(product(1L, "Keyboard", 50000));
        if (failure == null) {
            when(aiDescriptionClient.generate("Keyboard", 50000)).thenReturn("비밀 설명 본문입니다.");
            productDescriptionService.generate(1L);
        } else {
            when(aiDescriptionClient.generate("Keyboard", 50000)).thenThrow(failure);
            assertThatThrownBy(() -> productDescriptionService.generate(1L))
                .isInstanceOf(RuntimeException.class);
        }

        assertThat(output.getAll())
            .containsPattern("AI usage productId=1 outcome=" + outcome + " elapsedMs=\\d+")
            .doesNotContain("비밀 설명 본문");
    }

    static Stream<Arguments> aiOutcomes() {
        return Stream.of(
            arguments(null, "success"),
            arguments(new AiTimeoutException("t"), "timeout"),
            arguments(new AiUnavailableException("u"), "unavailable"),
            arguments(new AiClientException("c"), "error"),
            arguments(new IllegalStateException("bug"), "error"));
    }

    @Test
    void aiFailureBecomesBadGateway() {
        when(productService.findById(1L)).thenReturn(product(1L, "Keyboard", 50000));
        when(aiDescriptionClient.generate("Keyboard", 50000))
            .thenThrow(new AiClientException("model returned 500"));

        assertThatThrownBy(() -> productDescriptionService.generate(1L))
            .satisfies(ex -> assertErrorCode(ex, ErrorCode.AI_SERVICE_ERROR));
    }

    @Test
    void aiTimeoutBecomesGatewayTimeout() {
        when(productService.findById(1L)).thenReturn(product(1L, "Keyboard", 50000));
        when(aiDescriptionClient.generate("Keyboard", 50000))
            .thenThrow(new AiTimeoutException("no response in 10s"));

        assertThatThrownBy(() -> productDescriptionService.generate(1L))
            .satisfies(ex -> assertErrorCode(ex, ErrorCode.AI_SERVICE_TIMEOUT));
    }

    // 요청 한도 초과(429) 등 일시적으로 쓸 수 없는 상황은 다시 시도할 수 있다는 뜻으로 503
    @Test
    void aiUnavailableBecomesServiceUnavailable() {
        when(productService.findById(1L)).thenReturn(product(1L, "Keyboard", 50000));
        when(aiDescriptionClient.generate("Keyboard", 50000))
            .thenThrow(new AiUnavailableException("rate limited"));

        assertThatThrownBy(() -> productDescriptionService.generate(1L))
            .satisfies(ex -> assertErrorCode(ex, ErrorCode.AI_SERVICE_UNAVAILABLE));
    }

    // null, 빈 문자열, 공백만 있는 응답은 쓸 수 없는 응답이므로 502
    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\n\t"})
    void blankAiResponseBecomesBadGateway(String description) {
        when(productService.findById(1L)).thenReturn(product(1L, "Keyboard", 50000));
        when(aiDescriptionClient.generate("Keyboard", 50000)).thenReturn(description);

        assertThatThrownBy(() -> productDescriptionService.generate(1L))
            .satisfies(ex -> assertErrorCode(ex, ErrorCode.AI_SERVICE_ERROR));
    }

    // AI 예외가 아닌 오류(우리 코드의 버그 등)는 502로 감추지 않고 그대로 올려 500으로 처리되게 한다
    @Test
    void unexpectedErrorIsNotConvertedToAiError() {
        when(productService.findById(1L)).thenReturn(product(1L, "Keyboard", 50000));
        when(aiDescriptionClient.generate("Keyboard", 50000))
            .thenThrow(new IllegalStateException("bug"));

        assertThatThrownBy(() -> productDescriptionService.generate(1L))
            .isInstanceOf(IllegalStateException.class);
    }

    // DB에서 읽어 온 것처럼 id가 채워진 Product를 만든다
    private Product product(Long id, String name, Integer price) {
        Product product = new Product(name, price);
        ReflectionTestUtils.setField(product, "id", id);
        return product;
    }

    private void assertErrorCode(Throwable ex, ErrorCode expected) {
        assertThat(ex).isInstanceOf(BusinessException.class);
        assertThat(((BusinessException) ex).getErrorCode()).isEqualTo(expected);
    }
}
