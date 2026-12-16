package com.example.product_api.category;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Null;
import jakarta.validation.constraints.Size;

// POST /categories 요청 본문 전용 클래스
public class CategoryRequest {

    @Null(message = "id must not be provided")
    private Long id;

    @NotBlank(message = "name must not be blank")
    @Size(max = 50, message = "name must be at most 50 characters")
    private String name;

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public void setName(String name) {
        this.name = name;
    }
}
