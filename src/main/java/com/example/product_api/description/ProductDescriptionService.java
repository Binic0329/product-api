package com.example.product_api.description;

import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import com.example.product_api.ai.AiClientException;
import com.example.product_api.ai.AiDescriptionClient;
import com.example.product_api.ai.AiRateLimiter;
import com.example.product_api.ai.AiTimeoutException;
import com.example.product_api.ai.AiUnavailableException;
import com.example.product_api.common.error.BusinessException;
import com.example.product_api.common.error.ErrorCode;
import com.example.product_api.product.Product;
import com.example.product_api.product.ProductService;

@Service
public class ProductDescriptionService {

    private static final Logger log = LoggerFactory.getLogger(ProductDescriptionService.class);

    private final ProductService productService;
    private final AiDescriptionClient aiDescriptionClient;
    private final AiRateLimiter aiRateLimiter;

    public ProductDescriptionService(
        ProductService productService, AiDescriptionClient aiDescriptionClient, AiRateLimiter aiRateLimiter
    ) {
        this.productService = productService;
        this.aiDescriptionClient = aiDescriptionClient;
        this.aiRateLimiter = aiRateLimiter;
    }

    // AI 호출은 느릴 수 있어서, DB 트랜잭션을 잡은 채 기다리지 않도록 @Transactional을 붙이지 않는다
    public ProductDescriptionResponse generate(Long id) {
        Product product = productService.findById(id);   // 없으면 404, AI는 호출하지 않음

        // 404 다음에 검사해서 없는 상품 요청은 한도를 쓰지 않는다
        if (!aiRateLimiter.tryAcquire()) {
            log.warn("AI request limit exceeded (productId={})", id);
            throw new BusinessException(ErrorCode.AI_RATE_LIMIT_EXCEEDED);
        }

        String outcome = "error";
        long startedAt = System.nanoTime();
        try {
            String description = aiDescriptionClient.generate(product.getName(), product.getPrice());
            // AI가 응답은 했지만 쓸 수 있는 내용이 없으면 502
            if (description == null || description.isBlank()) {
                log.warn("AI returned blank description (productId={})", id);
                throw new BusinessException(ErrorCode.AI_SERVICE_ERROR);
            }
            outcome = "success";
            return new ProductDescriptionResponse(product.getId(), description);
        } catch (AiTimeoutException ex) {
            outcome = "timeout";
            // 원인은 서버 로그에만 남기고 응답에는 고정 메시지만 보낸다
            log.warn("AI description timed out (productId={})", id, ex);
            throw new BusinessException(ErrorCode.AI_SERVICE_TIMEOUT);
        } catch (AiUnavailableException ex) {
            outcome = "unavailable";
            log.warn("AI description unavailable (productId={})", id, ex);
            throw new BusinessException(ErrorCode.AI_SERVICE_UNAVAILABLE);
        } catch (AiClientException ex) {
            log.warn("AI description failed (productId={})", id, ex);
            throw new BusinessException(ErrorCode.AI_SERVICE_ERROR);
        } finally {
            // 성공·실패와 관계없이 AI 호출 1번마다 사용량 1줄. 설명 본문은 남기지 않는다
            long elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedAt);
            log.info("AI usage productId={} outcome={} elapsedMs={}", id, outcome, elapsedMs);
        }
    }
}
