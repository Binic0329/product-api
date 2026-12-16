package com.example.product_api.category;

import java.util.List;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import com.example.product_api.common.error.BusinessException;
import com.example.product_api.common.error.ErrorCode;

@Service
public class CategoryService {

    private final CategoryRepository categoryRepository;

    public CategoryService(CategoryRepository categoryRepository) {
        this.categoryRepository = categoryRepository;
    }

    public List<Category> findAll() {
        return categoryRepository.findAll(Sort.by("id"));
    }

    // 미리 조회해서 확인하면 동시 요청이 둘 다 통과하므로, DB의 UNIQUE 제약 위반을 409로 바꾼다
    public Category create(String name) {
        try {
            return categoryRepository.saveAndFlush(new Category(name));
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(ErrorCode.CATEGORY_DUPLICATE);
        }
    }
}
