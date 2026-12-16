package com.example.product_api.product;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

// 인터페이스만 선언하면 Spring Data JPA가 findAll, findById, save, delete 등을 자동으로 구현해 준다
// JpaSpecificationExecutor는 검색 조건(Specification)을 받는 findAll(조건, 정렬)을 추가해 준다
public interface ProductRepository extends JpaRepository<Product, Long>, JpaSpecificationExecutor<Product> {
}
