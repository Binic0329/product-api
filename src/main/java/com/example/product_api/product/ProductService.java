package com.example.product_api.product;

import java.util.List;

import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class ProductService {

    private final ProductRepository productRepository;

    public ProductService(ProductRepository productRepository) {
        this.productRepository = productRepository;
    }

    // 검색·가격 범위·정렬. 조건이 없으면 전체를 id 오름차순으로 돌려준다
    public List<Product> findAll(ProductSearchCondition condition) {
        Specification<Product> spec = Specification.unrestricted();

        String q = condition.getQ() == null ? "" : condition.getQ().trim();
        if (!q.isEmpty()) {
            // 대소문자는 DB 설정과 무관하게 lower()로 맞추고, %와 _는 와일드카드가 아니라 글자로 검색한다
            String pattern = "%" + escapeLike(q.toLowerCase()) + "%";
            spec = spec.and((root, query, cb) -> cb.like(cb.lower(root.get("name")), pattern, LIKE_ESCAPE));
        }
        if (condition.getMinPrice() != null) {
            spec = spec.and((root, query, cb) -> cb.greaterThanOrEqualTo(root.get("price"), condition.getMinPrice()));
        }
        if (condition.getMaxPrice() != null) {
            spec = spec.and((root, query, cb) -> cb.lessThanOrEqualTo(root.get("price"), condition.getMaxPrice()));
        }

        // 값이 같은 상품의 순서가 요청마다 달라지지 않도록 id를 2차 기준으로 붙인다
        Sort sort = Sort.by(Sort.Direction.fromString(condition.getOrder()), condition.getSort());
        if (!"id".equals(condition.getSort())) {
            sort = sort.and(Sort.by(Sort.Direction.ASC, "id"));
        }
        return productRepository.findAll(spec, sort);
    }

    private static final char LIKE_ESCAPE = '!';

    private static String escapeLike(String text) {
        return text.replace("!", "!!").replace("%", "!%").replace("_", "!_");
    }

    public Product findById(Long id) {
        return productRepository.findById(id)
            .orElseThrow(() -> new ProductNotFoundException(id));
    }

    // id는 DB가 자동으로 정하므로 중복 검사가 필요 없다
    @Transactional
    public Product create(ProductRequest request) {
        return productRepository.save(new Product(request.getName(), request.getPrice()));
    }

    // @Transactional 안에서 조회한 Entity의 값을 바꾸면, 메서드가 끝날 때 JPA가 UPDATE를 자동 실행한다
    @Transactional
    public Product update(Long id, ProductRequest request) {
        Product product = findById(id);
        product.changeInfo(request.getName(), request.getPrice());
        return product;
    }

    // 설명만 바꾸고 이름·가격은 그대로 둔다 (변경 감지로 UPDATE 실행)
    @Transactional
    public Product updateDescription(Long id, String description) {
        Product product = findById(id);
        product.changeDescription(description);
        return product;
    }

    @Transactional
    public void delete(Long id) {
        Product product = findById(id);
        productRepository.delete(product);
    }
}
