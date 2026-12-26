package com.example.ecapi.integration.cache;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.ecapi.service.category.CategoryService;
import com.example.ecapi.service.category.dto.CategoryResult;
import com.example.ecapi.service.category.dto.CreateCategory;
import com.example.ecapi.support.IntegrationTest;
import com.example.ecapi.testsupport.data.TestData;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.CacheManager;
import org.springframework.cache.interceptor.SimpleKey;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * CategoryService の {@code @Cacheable("categories")} と {@code @CacheEvict(allEntries = true)}
 * を確かめる。
 *
 * <p>create の直後（待たずに）新しい一覧が返ることを確かめる。RedisCacheWriter が非同期のままだと {@code allEntries =
 * true}（RedisCache#clear）が遅れて効き、このテストは失敗する（CacheConfig の immediateWrites）。
 */
@IntegrationTest
@DisplayName("キャッシュ: カテゴリ")
class CategoryCacheIntegrationTest {

    @Autowired private CategoryService categoryService;
    @Autowired private CacheManager cacheManager;
    @Autowired private JdbcTemplate jdbc;

    @Test
    @DisplayName("findAll の結果はキャッシュされ、create するとキャッシュが消えて新しいカテゴリも返る")
    @TestData("testdata/integration/base.yml")
    void findAll_isCachedAndEvictedOnCreate() {
        assertThat(categoryService.findAll())
                .extracting(CategoryResult::name)
                .containsExactly("周辺機器");
        assertThat(categoriesCacheEntry()).isNotNull();

        // キャッシュを通らない DB への直接追加は、キャッシュが消えるまで見えない
        jdbc.update("INSERT INTO category (id, name) VALUES (6002, 'DB直接追加')");
        assertThat(categoryService.findAll())
                .extracting(CategoryResult::name)
                .containsExactly("周辺機器");

        categoryService.create(new CreateCategory("ノートPC"));

        assertThat(categoriesCacheEntry()).isNull();
        assertThat(categoryService.findAll())
                .extracting(CategoryResult::name)
                .containsExactlyInAnyOrder("周辺機器", "DB直接追加", "ノートPC");
    }

    private Object categoriesCacheEntry() {
        return cacheManager.getCache("categories").get(SimpleKey.EMPTY);
    }
}
