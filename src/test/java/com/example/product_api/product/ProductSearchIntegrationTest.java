package com.example.product_api.product;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import com.example.product_api.TestApiKey;
import com.example.product_api.TestcontainersConfiguration;
import com.jayway.jsonpath.JsonPath;

// GET /products의 검색·필터·정렬이 실제 MySQL 컨테이너에서 동작하는지 확인한다
@Import(TestcontainersConfiguration.class)
@SpringBootTest
class ProductSearchIntegrationTest {

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private ProductRepository productRepository;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).defaultRequest(TestApiKey.defaultRequest()).build();
        productRepository.deleteAll();   // 테스트용 MySQL 컨테이너만 비운다
        productRepository.saveAll(List.of(
            new Product("Keyboard", 50000),
            new Product("Mechanical keyboard", 120000),
            new Product("Mouse", 30000),
            new Product("Mouse Pad", 30000),
            new Product("100% Cotton Cable", 5000),
            new Product("100X Cable", 7000),
            new Product("a_b", 1000),
            new Product("axb", 2000)));
    }

    // 파라미터가 없으면 전부 id 오름차순으로 나온다 (기존 동작)
    @Test
    void withoutParametersReturnsAllInIdOrder() throws Exception {
        List<String> names = names(get("/products"));

        assertThat(names).containsExactly("Keyboard", "Mechanical keyboard", "Mouse", "Mouse Pad",
            "100% Cotton Cable", "100X Cable", "a_b", "axb");
    }

    @Test
    void searchMatchesPartOfNameIgnoringCase() throws Exception {
        assertThat(names(get("/products").param("q", "KEYBOARD")))
            .containsExactly("Keyboard", "Mechanical keyboard");
        assertThat(names(get("/products").param("q", "chanical")))
            .containsExactly("Mechanical keyboard");
    }

    @Test
    void searchWithNoMatchReturnsEmptyList() throws Exception {
        assertThat(names(get("/products").param("q", "nothing-like-this"))).isEmpty();
    }

    @Test
    void blankSearchIsIgnored() throws Exception {
        assertThat(names(get("/products").param("q", "   "))).hasSize(8);
    }

    // %와 _는 와일드카드가 아니라 글자 그대로 검색한다
    @Test
    void searchTreatsPercentAndUnderscoreAsPlainCharacters() throws Exception {
        assertThat(names(get("/products").param("q", "100%"))).containsExactly("100% Cotton Cable");
        assertThat(names(get("/products").param("q", "a_b"))).containsExactly("a_b");
    }

    // 가격 범위는 양 끝을 포함한다
    @Test
    void priceRangeIncludesBothBoundaries() throws Exception {
        assertThat(names(get("/products").param("minPrice", "30000").param("maxPrice", "50000")))
            .containsExactly("Keyboard", "Mouse", "Mouse Pad");
        assertThat(names(get("/products").param("minPrice", "50001").param("maxPrice", "119999")))
            .isEmpty();
    }

    @Test
    void minPriceAndMaxPriceCanBeUsedAlone() throws Exception {
        assertThat(names(get("/products").param("minPrice", "120000")))
            .containsExactly("Mechanical keyboard");
        assertThat(names(get("/products").param("maxPrice", "1000"))).containsExactly("a_b");
    }

    @Test
    void sortByPriceAscendingAndDescending() throws Exception {
        assertThat(names(get("/products").param("sort", "price")))
            .containsExactly("a_b", "axb", "100% Cotton Cable", "100X Cable", "Mouse", "Mouse Pad",
                "Keyboard", "Mechanical keyboard");
        assertThat(names(get("/products").param("sort", "price").param("order", "desc")))
            .containsExactly("Mechanical keyboard", "Keyboard", "Mouse", "Mouse Pad",
                "100X Cable", "100% Cotton Cable", "axb", "a_b");
    }

    // 가격이 같은 Mouse와 Mouse Pad는 어느 방향이든 id 순서(Mouse가 먼저)로 나온다
    @Test
    void equalValuesAreOrderedByIdWhateverTheDirection() throws Exception {
        List<String> ascending = names(get("/products").param("sort", "price"));
        List<String> descending = names(get("/products").param("sort", "price").param("order", "desc"));

        assertThat(ascending.indexOf("Mouse")).isLessThan(ascending.indexOf("Mouse Pad"));
        assertThat(descending.indexOf("Mouse")).isLessThan(descending.indexOf("Mouse Pad"));
    }

    @Test
    void sortByNameAndByIdDescending() throws Exception {
        assertThat(names(get("/products").param("sort", "name").param("q", "mouse")))
            .containsExactly("Mouse", "Mouse Pad");
        assertThat(names(get("/products").param("sort", "id").param("order", "desc")).get(0))
            .isEqualTo("axb");
    }

    @Test
    void searchFilterAndSortWorkTogether() throws Exception {
        assertThat(names(get("/products").param("q", "o").param("minPrice", "30000")
                .param("sort", "price").param("order", "desc")))
            .containsExactly("Mechanical keyboard", "Keyboard", "Mouse", "Mouse Pad");
    }

    @Test
    void invalidParametersReturnBadRequestAndDoNotTouchData() throws Exception {
        mockMvc.perform(get("/products").param("sort", "description")).andExpect(status().isBadRequest());
        mockMvc.perform(get("/products").param("minPrice", "10").param("maxPrice", "9"))
            .andExpect(status().isBadRequest());

        assertThat(productRepository.count()).isEqualTo(8);
    }

    private List<String> names(MockHttpServletRequestBuilder request) throws Exception {
        String body = mockMvc.perform(request).andExpect(status().isOk())
            .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$[*].name");
    }
}
