package com.example.ecapi.integration.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.example.ecapi.service.category.CategoryService;
import com.example.ecapi.service.category.dto.CategoryResult;
import com.example.ecapi.service.category.dto.CreateCategory;
import com.example.ecapi.support.IntegrationTest;
import com.example.ecapi.testsupport.data.TestData;
import java.time.Duration;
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
 * <p>{@code allEntries = true} は RedisCache の {@code clear()} になり、Lettuce 使用時は非同期に実行される。 そのため
 * create の直後はまだ古い一覧が返ることがあり、ここでは消えるのを待ってから確かめる。
 */
@IntegrationTest
@DisplayName("キャッシュ: カテゴリ")
class CategoryCacheIntegrationTest {

    private static final Duration TIMEOUT = Duration.ofSeconds(5);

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
        await().atMost(TIMEOUT).until(() -> categoriesCacheEntry() != null);

        // キャッシュを通らない DB への直接追加は、キャッシュが消えるまで見えない
        jdbc.update("INSERT INTO category (id, name) VALUES (6002, 'DB直接追加')");
        assertThat(categoryService.findAll())
                .extracting(CategoryResult::name)
                .containsExactly("周辺機器");

        categoryService.create(new CreateCategory("ノートPC"));

        await().atMost(TIMEOUT).until(() -> categoriesCacheEntry() == null);
        assertThat(categoryService.findAll())
                .extracting(CategoryResult::name)
                .containsExactlyInAnyOrder("周辺機器", "DB直接追加", "ノートPC");
    }

    private Object categoriesCacheEntry() {
        return cacheManager.getCache("categories").get(SimpleKey.EMPTY);
    }
}
