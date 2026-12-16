package com.example.product_api.product;

import jakarta.validation.constraints.AssertTrue;

// PUT /products/{id}/category 요청 본문. null은 해제이고, 필드를 빠뜨린 요청({})은 실수로 지우지 않도록 거절한다
public class ProductCategoryRequest {

    private Long categoryId;

    private boolean provided;

    @AssertTrue(message = "categoryId must be provided")
    public boolean isProvided() {
        return provided;
    }

    public Long getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(Long categoryId) {
        this.categoryId = categoryId;
        this.provided = true;
    }
}
