package com.example.product_api.product;

import com.example.product_api.category.CategoryRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.test.util.ReflectionTestUtils;

class ProductServiceTest {

    private ProductRepository productRepository;
    private ProductService productService;

    @BeforeEach
    void setUp() {
        // 실제 DB 대신 Mockito로 만든 가짜 Repository를 넣어 Service 규칙만 검증한다
        productRepository = mock(ProductRepository.class);
        productService = new ProductService(productRepository, mock(CategoryRepository.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void findAllReturnsProductsFromRepository() {
        when(productRepository.findAll(any(Specification.class), any(Sort.class)))
            .thenReturn(List.of(product(1L, "Keyboard", 50000)));

        assertThat(productService.findAll(new ProductSearchCondition())).hasSize(1);
    }

    // 기본값은 id 오름차순
    @Test
    @SuppressWarnings("unchecked")
    void findAllSortsByIdAscendingByDefault() {
        productService.findAll(new ProductSearchCondition());

        assertThat(capturedSort()).isEqualTo(Sort.by(Sort.Direction.ASC, "id"));
    }

    // 값이 같은 상품의 순서가 요청마다 달라지지 않도록 id를 2차 기준으로 붙인다
    @Test
    @SuppressWarnings("unchecked")
    void findAllAddsIdAsSecondarySortKey() {
        ProductSearchCondition condition = new ProductSearchCondition();
        condition.setSort("price");
        condition.setOrder("DESC");

        productService.findAll(condition);

        assertThat(capturedSort()).isEqualTo(
            Sort.by(Sort.Order.desc("price"), Sort.Order.asc("id")));
    }

    @SuppressWarnings("unchecked")
    private Sort capturedSort() {
        ArgumentCaptor<Sort> captor = ArgumentCaptor.forClass(Sort.class);
        verify(productRepository).findAll(any(Specification.class), captor.capture());
        return captor.getValue();
    }

    @Test
    void findByIdReturnsProduct() {
        when(productRepository.findById(1L)).thenReturn(Optional.of(product(1L, "Keyboard", 50000)));

        assertThat(productService.findById(1L).getName()).isEqualTo("Keyboard");
    }

    @Test
    void findByIdThrowsNotFoundWhenMissing() {
        when(productRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.findById(99L))
            .isInstanceOf(ProductNotFoundException.class);
    }

    @Test
    void createSavesNewProductFromRequest() {
        when(productRepository.save(any(Product.class))).thenAnswer(invocation -> {
            Product saved = invocation.getArgument(0);
            ReflectionTestUtils.setField(saved, "id", 1L);   // DB가 id를 정하는 것을 흉내 낸다
            return saved;
        });

        Product created = productService.create(new ProductRequest("Keyboard", 50000));

        ArgumentCaptor<Product> captor = ArgumentCaptor.forClass(Product.class);
        verify(productRepository).save(captor.capture());
        assertThat(captor.getValue().getName()).isEqualTo("Keyboard");
        assertThat(captor.getValue().getPrice()).isEqualTo(50000);
        assertThat(created.getId()).isEqualTo(1L);
    }

    @Test
    void updateChangesNameAndPriceButKeepsId() {
        when(productRepository.findById(1L)).thenReturn(Optional.of(product(1L, "Keyboard", 50000)));

        Product updated = productService.update(1L, new ProductRequest("New Keyboard", 55000));

        assertThat(updated.getId()).isEqualTo(1L);
        assertThat(updated.getName()).isEqualTo("New Keyboard");
        assertThat(updated.getPrice()).isEqualTo(55000);
    }

    @Test
    void updateThrowsNotFoundWhenMissing() {
        when(productRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.update(99L, new ProductRequest("Ghost", 1000)))
            .isInstanceOf(ProductNotFoundException.class);
    }

    // 상품 수정(이름·가격)은 저장된 설명을 지우지 않는다
    @Test
    void updateKeepsSavedDescription() {
        Product keyboard = product(1L, "Keyboard", 50000);
        keyboard.changeDescription("검토한 설명입니다.");
        when(productRepository.findById(1L)).thenReturn(Optional.of(keyboard));

        Product updated = productService.update(1L, new ProductRequest("New Keyboard", 55000));

        assertThat(updated.getName()).isEqualTo("New Keyboard");
        assertThat(updated.getDescription()).isEqualTo("검토한 설명입니다.");
    }

    @Test
    void updateDescriptionChangesOnlyDescription() {
        when(productRepository.findById(1L)).thenReturn(Optional.of(product(1L, "Keyboard", 50000)));

        Product updated = productService.updateDescription(1L, "검토한 설명입니다.");

        assertThat(updated.getDescription()).isEqualTo("검토한 설명입니다.");
        assertThat(updated.getName()).isEqualTo("Keyboard");
        assertThat(updated.getPrice()).isEqualTo(50000);
    }

    @Test
    void updateDescriptionThrowsNotFoundWhenMissing() {
        when(productRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.updateDescription(99L, "설명"))
            .isInstanceOf(ProductNotFoundException.class);
    }

    @Test
    void deleteRemovesProduct() {
        Product keyboard = product(1L, "Keyboard", 50000);
        when(productRepository.findById(1L)).thenReturn(Optional.of(keyboard));

        productService.delete(1L);

        verify(productRepository).delete(keyboard);
    }

    @Test
    void deleteThrowsNotFoundWhenMissing() {
        when(productRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> productService.delete(99L))
            .isInstanceOf(ProductNotFoundException.class);
        verify(productRepository, never()).delete(any(Product.class));
    }

    // DB에서 읽어 온 것처럼 id가 채워진 Product를 만든다
    private Product product(Long id, String name, Integer price) {
        Product product = new Product(name, price);
        ReflectionTestUtils.setField(product, "id", id);
        return product;
    }

}
