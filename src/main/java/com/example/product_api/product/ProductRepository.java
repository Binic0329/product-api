package com.example.product_api.product;

import java.util.List;
import java.util.Optional;

import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

// 인터페이스만 선언하면 Spring Data JPA가 findAll, findById, save, delete 등을 자동으로 구현해 준다
// JpaSpecificationExecutor는 검색 조건(Specification)을 받는 findAll(조건, 정렬)을 추가해 준다
public interface ProductRepository extends JpaRepository<Product, Long>, JpaSpecificationExecutor<Product> {

    // 응답 변환은 트랜잭션 밖(open-in-view=false)이라, 조회할 때 카테고리를 함께 가져온다 (N+1 방지)
    @Override
    @EntityGraph(attributePaths = "category")
    Optional<Product> findById(Long id);

    @Override
    @EntityGraph(attributePaths = "category")
    List<Product> findAll(Specification<Product> spec, Sort sort);
}
