package com.example.ecapi.support;

import java.util.List;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.springframework.context.ApplicationContext;
import org.springframework.data.redis.connection.RedisConnection;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/**
 * 統合テストの後片付けを行う JUnit5 拡張。
 *
 * <p>統合テストではアプリ自身が行を作る（注文・カート・セッションなど）ため、{@code @TestData} で投入したテーブルだけを消しても
 * データが残る。そこで各テストの後に次を行い、テスト同士が実行順に依存しないようにする。
 *
 * <ul>
 *   <li>Flyway の管理表以外の全テーブルを {@code TRUNCATE ... RESTART IDENTITY CASCADE}
 *   <li>Redis を {@code FLUSHDB}（セッション・キャッシュ・レート制限のバケットを消す）
 * </ul>
 */
public class DatabaseCleanupExtension implements AfterEachCallback {

    @Override
    public void afterEach(ExtensionContext context) {
        ApplicationContext springContext = SpringExtension.getApplicationContext(context);

        JdbcTemplate jdbcTemplate = springContext.getBean(JdbcTemplate.class);
        List<String> tables =
                jdbcTemplate.queryForList(
                        """
                        SELECT tablename FROM pg_tables
                        WHERE schemaname = 'public' AND tablename <> 'flyway_schema_history'
                        """,
                        String.class);
        if (!tables.isEmpty()) {
            jdbcTemplate.execute(
                    "TRUNCATE TABLE " + String.join(", ", tables) + " RESTART IDENTITY CASCADE");
        }

        try (RedisConnection connection =
                springContext.getBean(RedisConnectionFactory.class).getConnection()) {
            connection.serverCommands().flushDb();
        }
    }
}
