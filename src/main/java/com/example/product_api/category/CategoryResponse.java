package com.example.product_api.category;

// 카테고리 응답. 상품 응답 안의 category 필드에도 같은 모양을 쓴다
public record CategoryResponse(Long id, String name) {

    public static CategoryResponse from(Category category) {
        return new CategoryResponse(category.getId(), category.getName());
    }
}
