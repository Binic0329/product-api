package com.example.product_api.product;

import com.example.product_api.category.CategoryResponse;

// 상품 응답 전용 클래스. Entity를 그대로 응답하지 않고, JSON 필드와 순서(id, name, price, description, category)를 여기서 정한다
public record ProductResponse(Long id, String name, Integer price, String description,
                              CategoryResponse category) {

    public static ProductResponse from(Product product) {
        return new ProductResponse(
            product.getId(),
            product.getName(),
            product.getPrice(),
            product.getDescription(),
            product.getCategory() == null ? null : CategoryResponse.from(product.getCategory())
        );
    }
}
