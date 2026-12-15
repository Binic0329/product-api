package com.example.product_api.product;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ProductTest {

    // 상품 수정은 이름과 가격만 바꾸고, 검토해서 저장한 설명은 그대로 둔다
    @Test
    void changeInfoKeepsDescription() {
        Product product = new Product("Keyboard", 50000);
        product.changeDescription("검토한 설명입니다.");

        product.changeInfo("Mouse", 25000);

        assertThat(product.getName()).isEqualTo("Mouse");
        assertThat(product.getPrice()).isEqualTo(25000);
        assertThat(product.getDescription()).isEqualTo("검토한 설명입니다.");
    }

    @Test
    void changeDescriptionKeepsNameAndPrice() {
        Product product = new Product("Keyboard", 50000);

        product.changeDescription("새 설명입니다.");

        assertThat(product.getName()).isEqualTo("Keyboard");
        assertThat(product.getPrice()).isEqualTo(50000);
        assertThat(product.getDescription()).isEqualTo("새 설명입니다.");
    }
}
