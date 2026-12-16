package com.example.product_api.product;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

// GET /products의 쿼리 파라미터 전용 클래스 (DB와 연결되지 않음). 파라미터가 없으면 기본값이 쓰인다
public class ProductSearchCondition {

    // 이름 컬럼이 varchar(255)라서 더 긴 검색어는 의미가 없다
    @Size(max = 255, message = "q must be at most 255 characters")
    private String q;

    @Min(value = 0, message = "minPrice must be greater than or equal to 0")
    private Integer minPrice;

    @Min(value = 0, message = "maxPrice must be greater than or equal to 0")
    private Integer maxPrice;

    // 없는 카테고리 id면 빈 목록이다
    private Long categoryId;

    // 임의의 필드명을 그대로 정렬에 쓰지 않도록 허용 목록으로 제한한다
    @Pattern(regexp = "id|name|price", message = "sort must be one of: id, name, price")
    private String sort = "id";

    @Pattern(regexp = "asc|desc", flags = Pattern.Flag.CASE_INSENSITIVE, message = "order must be asc or desc")
    private String order = "asc";

    // 검증 전용 getter. 가격이 하나라도 없으면 비교하지 않는다
    @AssertTrue(message = "maxPrice must be greater than or equal to minPrice")
    public boolean isPriceRangeValid() {
        return minPrice == null || maxPrice == null || minPrice <= maxPrice;
    }

    public String getQ() {
        return q;
    }

    public Integer getMinPrice() {
        return minPrice;
    }

    public Integer getMaxPrice() {
        return maxPrice;
    }

    public Long getCategoryId() {
        return categoryId;
    }

    public void setCategoryId(Long categoryId) {
        this.categoryId = categoryId;
    }

    public String getSort() {
        return sort;
    }

    public String getOrder() {
        return order;
    }

    public void setQ(String q) {
        this.q = q;
    }

    public void setMinPrice(Integer minPrice) {
        this.minPrice = minPrice;
    }

    public void setMaxPrice(Integer maxPrice) {
        this.maxPrice = maxPrice;
    }

    public void setSort(String sort) {
        this.sort = sort;
    }

    public void setOrder(String order) {
        this.order = order;
    }
}
