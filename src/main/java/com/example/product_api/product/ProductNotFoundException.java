package com.example.product_api.product;

import com.example.product_api.common.error.BusinessException;
import com.example.product_api.common.error.ErrorCode;

// 없는 상품을 조회·수정·삭제하려 할 때. 응답은 404 "Product not found"
public class ProductNotFoundException extends BusinessException {

    public ProductNotFoundException(Long id) {
        super(ErrorCode.PRODUCT_NOT_FOUND, "Product not found (id=" + id + ")");
    }
}
