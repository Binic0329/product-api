-- Story 17: 상품 카테고리. 상품 여러 개가 카테고리 하나를 가리키며, 지정하지 않아도 된다 (기존 상품은 NULL)
-- 이름 중복은 UNIQUE 제약으로 막는다. 길이는 요청 검증(@Size(max = 50))과 맞춘다
CREATE TABLE categories (
    id   BIGINT      NOT NULL AUTO_INCREMENT,
    name VARCHAR(50) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uk_categories_name UNIQUE (name)
);

ALTER TABLE products
    ADD COLUMN category_id BIGINT NULL,
    ADD CONSTRAINT fk_products_category FOREIGN KEY (category_id) REFERENCES categories (id);
