package com.example.ecapi.config;

import com.example.ecapi.service.category.dto.CategoryResult;
import com.example.ecapi.service.product.dto.ProductResult;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.cache.RedisCacheManager;
import org.springframework.data.redis.cache.RedisCacheWriter;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.serializer.GenericJacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;

/**
 * 読み取り頻度が高いレスポンスをRedisにキャッシュする設定。
 *
 * <p>在庫のように別サービス（{@code OrderService}）経由で頻繁に更新される値は、
 * {@code @CacheEvict}だけでは追従できない（注文確定時の在庫減算がキャッシュを 無効化しないため）。そのため商品キャッシュ（products）はTTLを短く抑え、
 * 古い在庫数を表示し続ける期間を最大60秒に限定している。 カテゴリ（categories）は更新頻度が低くCategoryService経由でのみ変更されるため、 長めのTTL +
 * 更新時の明示的なCacheEvictで整合性を保っている。
 */
@Configuration
@EnableCaching
public class CacheConfig {

    private static final String PRODUCTS_CACHE = "products";
    private static final String CATEGORIES_CACHE = "categories";

    // transactionAware()で、@Transactionalメソッド内のCacheEvict/Cacheable操作を
    // トランザクションのコミット後まで遅延させる（ロールバック時にキャッシュだけ食い違うのを防ぐため）。
    // 注意: RedisCacheManagerをBeanにせずTransactionAwareCacheManagerProxyで包むと、
    // afterPropertiesSet()が呼ばれずwithInitialCacheConfigurationsの個別設定（シリアライザ・TTL）が
    // 読み込まれない。その場合キャッシュはcacheDefaultsで実行時生成されてしまうため、
    // RedisCacheManager自体をBeanとして返す。
    @Bean
    public RedisCacheManager cacheManager(RedisConnectionFactory connectionFactory) {
        // Jackson 3はjava.time対応が標準で組み込まれ、日時もISO文字列で出力されるのがデフォルト
        // （Jackson 2時代のJavaTimeModule登録・WRITE_DATES_AS_TIMESTAMPS無効化は不要）。
        JsonMapper mapper = JsonMapper.builder().build();

        RedisCacheConfiguration baseConfig =
                RedisCacheConfiguration.defaultCacheConfig()
                        .serializeKeysWith(
                                RedisSerializationContext.SerializationPair.fromSerializer(
                                        new StringRedisSerializer()))
                        .serializeValuesWith(
                                RedisSerializationContext.SerializationPair.fromSerializer(
                                        new GenericJacksonJsonRedisSerializer(mapper)));

        // GenericJacksonJsonRedisSerializerにカスタムJsonMapperを渡すと型情報（@class）が付かず、
        // 読み出し時にLinkedHashMapとして復元されてClassCastExceptionになる。
        // そのためキャッシュごとに復元先の型を明示したシリアライザを使う
        // （デフォルトタイピングを有効化する方式はデシリアライズ脆弱性の懸念があるため採らない）。
        JavaType categoryListType =
                mapper.getTypeFactory().constructCollectionType(List.class, CategoryResult.class);
        JavaType productType = mapper.getTypeFactory().constructType(ProductResult.class);

        // Lettuce を使う場合、既定の RedisCacheWriter は書き込み・削除を非同期に実行する。
        // @CacheEvict(allEntries = true)（RedisCache#clear）が数秒遅れて効き、更新直後の読み取りで
        // 古い一覧を返してしまうため、immediateWrites() でメソッドの戻りまでに Redis へ反映させる。
        RedisCacheWriter cacheWriter =
                RedisCacheWriter.create(connectionFactory, writer -> writer.immediateWrites());

        return RedisCacheManager.builder(cacheWriter)
                .cacheDefaults(baseConfig.entryTtl(Duration.ofMinutes(10)))
                .withInitialCacheConfigurations(
                        Map.of(
                                PRODUCTS_CACHE,
                                typedConfig(baseConfig, mapper, productType)
                                        .entryTtl(Duration.ofSeconds(60)),
                                CATEGORIES_CACHE,
                                typedConfig(baseConfig, mapper, categoryListType)
                                        .entryTtl(Duration.ofMinutes(10))))
                .transactionAware()
                .build();
    }

    private static RedisCacheConfiguration typedConfig(
            RedisCacheConfiguration baseConfig, JsonMapper mapper, JavaType type) {
        return baseConfig.serializeValuesWith(
                RedisSerializationContext.SerializationPair.fromSerializer(
                        new JacksonJsonRedisSerializer<>(mapper, type)));
    }
}
