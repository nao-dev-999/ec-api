# CI テスト方針

backend・batch・frontend のテストを「単体・スライス」「統合」「E2E」の3区分に分け、区分ごとに **粒度（何をどこまで本物で動かすか）** と **実行タイミング** を定める。

対象は `.github/workflows/` で動かす自動テスト。負荷試験（`gatling/`）は対象外とし、[gatling/README.md](../gatling/README.md) に従って手動で実行する。

---

## 1. 区分の定義

区分は「どこまでを本物で動かすか」で決める。

| 区分           | 本物で動かす範囲                                                                                             | モック・偽物にするもの                                            | 実行タイミング                 |
| -------------- | ------------------------------------------------------------------------------------------------------------ | ----------------------------------------------------------------- | ------------------------------ |
| 単体・スライス | 1クラス、または Spring の1層                                                                                 | テスト対象の外側（他の層・外部 API）                              | ローカル / PR / main への push |
| 統合           | 複数の層をまとめて（Spring 全体）                                                                            | システムの外側（外部 API）                                        | ローカル / PR / main への push |
| E2E            | ブラウザから画面を操作する流れ（frontend E2E は backend をモック API に差し替え、システム E2E はすべて本物） | frontend E2E: backend。システム E2E: 外部サービス（決済など）のみ | 夜間                           |

```
            ▲  E2E            少なく・主要な流れだけ
           ▲▲▲  統合           層のつながり・設定を確かめる
        ▲▲▲▲▲▲▲  単体・スライス  ロジックを網羅する
```

同じことを複数の区分で重ねて確かめない。分岐や境界値は単体・スライスで網羅し、統合は「つながって動くこと」の代表ケースだけ、E2E は「利用者が目的を果たせること」だけを確かめる。

---

## 2. 単体・スライス

### 粒度

| 種類                   | 書き方                                                       | 確かめること                                                              | 例                                                                |
| ---------------------- | ------------------------------------------------------------ | ------------------------------------------------------------------------- | ----------------------------------------------------------------- |
| 単体                   | `@ExtendWith(MockitoExtension.class)`（Spring を起動しない） | クラスの中の Java のロジック（分岐・変換・例外・計算）                    | `service/**/*ServiceTest`、batch の Processor / Reader / Listener |
| 単体（外部依存は本物） | Testcontainers で依存先だけ起動し、対象を `new` する         | 外部ミドルウェアと組み合わせて初めて成り立つロジック                      | `filter/RateLimitingFilterTest`（Redis）                          |
| スライス（Web層）      | `@WebMvcTest(XxxController.class)` + `@MockitoBean`          | URL の対応、パラメータの変換、JSON の形、例外からステータスコードへの変換 | `controller/**/*ControllerTest`                                   |
| スライス（DB層）       | `@DataJpaTest` + Testcontainers の PostgreSQL                | 自作のクエリ・Specification・論理削除など、DB と組み合わさる挙動          | `repository/*RepositoryTest`                                      |
| frontend 単体          | Vitest + jsdom                                               | 関数のロジック、コンポーネント単体の表示と操作                            | `src/**/*.test.ts(x)`                                             |

### ルール

- 業務ロジックの分岐・境界値・異常系は、この区分で網羅する。
- 時刻・乱数・外部 API に依存しない（時刻は `Clock` を注入して固定する）。
- DB は H2 ではなく、本番と同じ PostgreSQL（Testcontainers）を使う。
- getter / setter だけのクラスや、フレームワークの機能そのものはテストしない。
- `@Transactional`・`@Cacheable` など、Spring のプロキシで動く機能はこの区分では確かめられない。統合で確かめる。

---

## 3. 統合

### 粒度

| 種類                         | 書き方                                                                                    | 確かめること                                                                              | 例                              |
| ---------------------------- | ----------------------------------------------------------------------------------------- | ----------------------------------------------------------------------------------------- | ------------------------------- |
| backend 統合（Service 起点） | `@DataDrivenTest`（`@SpringBootTest` + Testcontainers の PostgreSQL・Redis）+ `@TestData` | トランザクション（ロールバック含む）、キャッシュの登録と削除、本物の検索条件              | `ProductServiceIntegrationTest` |
| backend 統合（HTTP 起点）    | `@SpringBootTest` + `@AutoConfigureMockMvc`（**フィルタあり**）                           | 認証・認可（`SecurityConfig`）、フィルタの登録と順序、主要 API の HTTP から DB までの流れ | （未作成）                      |
| batch 統合                   | `@SpringBatchTest` + Testcontainers                                                       | ジョブを最初から最後まで動かした結果                                                      | （未作成）                      |

### ルール

- API ごとに全部書くのではなく、確かめたい「つながり」ごとに代表ケースを書く。
  - 認証・認可: `SecurityConfig` のルールごとに「未ログインで 401」「権限不足で 403」「正しい権限で 2xx」を1本ずつ。
  - トランザクション: 失敗したら元に戻ることを、業務上重要な処理（注文確定など）で1本ずつ。
- テストデータは `@TestData` で各テストが投入し、後片付けする。テスト同士が実行順に依存しないようにする。
- `@MockitoBean` の組み合わせが違うと Spring のコンテキストが作り直され、遅くなる。統合テストのクラス間でなるべく構成を揃える。
- 外部 API（決済など）は WireMock などの偽サーバーにする。

---

## 4. E2E

### 粒度

ブラウザから画面を操作し、利用者が目的を果たせることを確かめる。対象は「壊れると売上や信頼に直結する流れ」に絞り、分岐の網羅はしない。

| 種類         | 本物で動かす範囲                                            | 確かめること                                                          | 例                              |
| ------------ | ----------------------------------------------------------- | --------------------------------------------------------------------- | ------------------------------- |
| frontend E2E | ブラウザ → frontend（backend は `e2e/mock-api/server.mjs`） | 画面遷移、フォーム送信、ログイン状態による表示の切り替え              | `frontend/e2e/*.spec.ts`        |
| システム E2E | ブラウザ → frontend → backend → PostgreSQL・Redis           | frontend と backend の API の食い違いを含め、全体がつながって動くこと | `frontend/e2e-system/*.spec.ts` |

| 対象の流れ（初期）                                                                | システム E2E のテスト   |
| --------------------------------------------------------------------------------- | ----------------------- |
| 顧客のログインとログアウト（ログアウト後はセッションが無効になる）                | `auth.spec.ts`          |
| 商品を探す → カートに入れる → クーポンを使って注文を確定する → 注文履歴で確認する | `order.spec.ts`         |
| 管理者が商品を登録・更新し、顧客の画面に反映される                                | `admin-product.spec.ts` |
| 従業員のログインと、権限のない画面に入れないこと（SALES を含む）                  | `auth.spec.ts`          |

顧客の会員登録は、現時点で画面・API とも無いため対象外。追加されたら最初の流れに加える。

### ルール

- 夜間ワークフロー（`.github/workflows/e2e-nightly.yml`）で実行する。PR の CI（`ci.yml`）では実行しない。
- 画面に関わる変更の PR では、マージ前に `e2e-nightly.yml` をそのブランチで手動実行（`workflow_dispatch`）して確かめることを推奨する。
- システム E2E の実行環境は CI のランナー上に毎回作る（ステージングなどの共有環境に依存しない）。PostgreSQL・Redis は `frontend/e2e-system/docker-compose.yml` で起動し、backend はビルドした bootJar を、frontend は `next build` したものを起動する（`frontend/playwright.system.config.ts` の `webServer`）。
- システム E2E のテストデータは `frontend/e2e-system/seed.sql` に置き、実行の最初に全テーブルを空にしてから入れる（`global-setup.ts`）。開発用の `db/seed/R__init_data.sql` には依存しない。
- ローカルでは `./gradlew :backend:bootJar` のあと、`frontend/` で `npm run test:e2e:system` を実行する（Docker が必要）。
- システム E2E は frontend E2E と同じ Playwright で書き、接続先（`NEXT_PUBLIC_API_BASE_URL`）だけを本物の backend に切り替える。モック API（`e2e/mock-api/server.mjs`）は backend のレスポンスの形に合わせて保つ。
- 画面の要素は役割で探す（`getByRole` など）。CSS クラスや見た目の文言の細部に依存しない。
- 失敗時に調べられるよう、トレース・スクリーンショット・backend のログを成果物として保存する。
- リトライは1回まで。リトライで通ったテストは不安定なテストとして扱う（7章）。

---

## 5. 実行タイミング

| タイミング                            | 単体・スライス | 統合 |         E2E          | 失敗したとき                                    |
| ------------------------------------- | :------------: | :--: | :------------------: | ----------------------------------------------- |
| ローカル（push 前）                   |       ○        | 任意 |         任意         | 直してから push する                            |
| PR（`main` 向け）                     |       ○        |  ○   |          －          | **マージ禁止**（必須チェック）                  |
| `main` への push（マージ後）          |       ○        |  ○   |          －          | すぐに修正するか、変更を revert する            |
| 夜間（毎日 03:00 JST、`main`）        |       －       |  －  |          ○           | 翌営業日中に原因を調べ、修正または issue 化する |
| リリース（`api-*` などのタグ push）前 |       －       |  －  | 直近の夜間結果を確認 | 夜間 E2E が失敗している間はリリースしない       |

- PR の CI（単体・スライス + 統合）は **10分以内** を目安にする。超えたら並列化（ジョブ分割・`--parallel`・`maxParallelForks`・Playwright の `--shard`）を検討する。
- 変更のあったディレクトリのテストだけを動かす（`dorny/paths-filter` による既存の仕組み）。
- 夜間 E2E は `.github/workflows/e2e-nightly.yml` の `schedule`（`cron: '0 18 * * *'`、UTC）で動かす。`schedule` はデフォルトブランチ（`main`）でのみ動く。手動実行用に `workflow_dispatch` も付けている。
- E2E を PR で動かさないため、画面が壊れる変更は最大で1日、マージ後に気づくことになる。これを受け入れる代わりに、PR の CI を速く保つ。

---

## 6. カバレッジと品質ゲート

- backend は JaCoCo の命令網羅率 50% を下限とする（`backend/build.gradle.kts` の `jacocoTestCoverageVerification`）。
- 重視するのは全体の数値ではなく、PR で変更したコードのカバレッジ（SonarQube の New Code）。数値を上げるためだけのテストは書かない。
- SonarQube の品質ゲートを通らない PR はマージしない。

---

## 7. 不安定なテスト（flaky）の扱い

- 再実行で通ったテストも「失敗」として扱い、issue を作る。
- 一時的に隔離（`@Disabled`、`test.skip`）する場合は、issue へのリンクと担当者をコメントに書く。期限を決めずに隔離しない。
- `main` の CI は常に成功している状態を保つ。

---

## 8. 現状との差分

この方針に対して、まだ揃っていないもの。

| 項目                                   | 状況                                                                           |
| -------------------------------------- | ------------------------------------------------------------------------------ |
| CI の `services:`（PostgreSQL・Redis） | テストは Testcontainers の接続先を使うため、使われていない可能性がある。要確認 |

### 揃えたもの

| 項目                                                                       | テスト                                                                                                                                                                         |
| -------------------------------------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------ |
| backend 統合（HTTP 起点）：認証・認可、フィルタ                            | `backend/src/test/java/com/example/ecapi/integration/security/`                                                                                                                |
| backend 統合（Service 起点）：トランザクション・同時実行・キャッシュ・検索 | `backend/src/test/java/com/example/ecapi/integration/{order,cache,product}/`                                                                                                   |
| batch 統合                                                                 | `batch/src/test/java/com/example/ecapi/batch/job/*/*JobIntegrationTest.java`                                                                                                   |
| frontend E2E：注文・クーポン・管理画面の商品管理                           | `frontend/e2e/checkout.spec.ts`、`frontend/e2e/admin-products.spec.ts`                                                                                                         |
| システム E2E                                                               | `frontend/e2e-system/`（`e2e-nightly.yml` の `system-e2e` ジョブ）。最初の実行で、商品一覧 API のレスポンス形式（ページ）と frontend（配列を期待）の食い違いを見つけて修正した |
