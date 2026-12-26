package com.example.ecapi.integration.cache;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.awaitility.Awaitility.await;

import com.example.ecapi.exception.ProductNotFoundException;
import com.example.ecapi.service.product.ProductService;
import com.example.ecapi.service.product.dto.UpdateProduct;
import com.example.ecapi.support.IntegrationTest;
import com.example.ecapi.testsupport.data.TestData;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * ProductService の {@code @Cacheable}・{@code @CacheEvict}（キャッシュ名 products、Redis）が効いていることを確かめる。
 *
 * <p>Service を Mockito で {@code new} する単体テストではプロキシが無いため、キャッシュは動かない。
 *
 * <p>Lettuce を使う RedisCacheWriter は既定で書き込み・削除を非同期に行うため、キャッシュの状態は {@code await()} で待ってから確かめる。
 */
@IntegrationTest
@DisplayName("キャッシュ: 商品")
class ProductCacheIntegrationTest {

    private static final long MOUSE = 3001;
    private static final Duration TIMEOUT = Duration.ofSeconds(5);

    @Autowired private ProductService productService;
    @Autowired private CacheManager cacheManager;
    @Autowired private JdbcTemplate jdbc;

    @Test
    @DisplayName("findById の結果はキャッシュされ、DB を直接書き換えても TTL 内は古い値を返す")
    @TestData("testdata/integration/base.yml")
    void findById_isCached() {
        assertThat(productService.findById(MOUSE).name()).isEqualTo("ワイヤレスマウス");
        await().atMost(TIMEOUT).until(() -> productsCache().get(MOUSE) != null);

        jdbc.update("UPDATE product SET name = '直接書き換え' WHERE id = ?", MOUSE);

        assertThat(productService.findById(MOUSE).name()).isEqualTo("ワイヤレスマウス");
    }

    @Test
    @DisplayName("update するとキャッシュが消え、次の findById は新しい値を返す")
    @TestData("testdata/integration/base.yml")
    void update_evictsCache() {
        var cached = productService.findById(MOUSE);
        await().atMost(TIMEOUT).until(() -> productsCache().get(MOUSE) != null);

        productService.update(
                new UpdateProduct(MOUSE, "静音マウス", null, null, null, null, cached.version()));

        await().atMost(TIMEOUT).until(() -> productsCache().get(MOUSE) == null);
        assertThat(productService.findById(MOUSE).name()).isEqualTo("静音マウス");
    }

    @Test
    @DisplayName("delete するとキャッシュが消え、削除済みの商品は取得できなくなる")
    @TestData("testdata/integration/base.yml")
    void delete_evictsCache() {
        productService.findById(MOUSE);
        await().atMost(TIMEOUT).until(() -> productsCache().get(MOUSE) != null);

        productService.delete(MOUSE);

        await().atMost(TIMEOUT).until(() -> productsCache().get(MOUSE) == null);
        assertThatThrownBy(() -> productService.findById(MOUSE))
                .isInstanceOf(ProductNotFoundException.class);
    }

    private Cache productsCache() {
        return cacheManager.getCache("products");
    }
}
