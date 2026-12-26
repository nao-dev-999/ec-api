package com.example.ecapi.support;

import com.example.ecapi.testsupport.data.TestDataExtension;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.junit.jupiter.SpringExtension;

/**
 * backend の統合テスト（docs/ci-test-policy.md の「統合」）に付ける合成アノテーション。
 *
 * <ul>
 *   <li>{@code @SpringBootTest}: 本番と同じ Bean 構成（SecurityConfig・フィルタ・キャッシュ・トランザクション）で起動する
 *   <li>{@code @AutoConfigureMockMvc}: フィルタを外さない MockMvc。認証・認可やレート制限も本番と同じ経路を通る
 *   <li>Testcontainers の PostgreSQL・Redis
 *   <li>{@link TestDataExtension}: {@code @TestData} で各テストのデータを投入する
 *   <li>{@link DatabaseCleanupExtension}: テスト後に全テーブルと Redis を空にする
 * </ul>
 *
 * <p>{@code @MockitoBean} を付けるとクラスごとに ApplicationContext（とコンテナ）が作り直されて遅くなるため、 統合テストでは原則としてモックを使わない。
 *
 * <p>ExtendWith の並び順に意味がある。afterEach は逆順に呼ばれるため、{@link DatabaseCleanupExtension} の TRUNCATE が
 * {@link TestDataExtension} の DELETE より先に走り、アプリが作った行（注文など）の外部キーで DELETE が失敗するのを防ぐ。
 */
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, IntegrationApi.class})
@ExtendWith({SpringExtension.class, TestDataExtension.class, DatabaseCleanupExtension.class})
public @interface IntegrationTest {}
