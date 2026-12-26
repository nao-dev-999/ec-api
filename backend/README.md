# ECサイトAPI - Spring Boot サンプル
![CI](https://github.com/kazuya2099/ec-api/actions/workflows/ci.yml/badge.svg)

管理画面向け（admin）と購入者向け（customer）の2系統のAPIを提供するECサイトバックエンド。

## 技術スタック

| 分類 | 内容                                         |
|------|--------------------------------------------|
| フレームワーク | Spring Boot 4.0.1 (Spring WebMVC)          |
| ORM | Hibernate 7.2（Spring Data JPA 経由）          |
| DB | PostgreSQL                                 |
| マイグレーション | Flyway                                     |
| 言語 | Java 25                                    |
| ビルド | Gradle 9.5.1 (Kotlin DSL)                  |
| コードフォーマット | Spotless 8.4.0 + Google Java Format 1.28.0 |
| カバレッジ計測 | JaCoCo                                     |
| 認証・セッション管理 | Spring Security + Spring Session Redis     |

## モジュール構成

`ec-api`直下のGradleマルチモジュール構成の1つ（`settings.gradle.kts`はリポジトリルート）。`entity`/`repository`は`core`モジュールに切り出して[`batch`](../batch/)と共有しており、`backend`と`batch`は互いに依存しない。

```
ec-api/
├── core/     … entity・repository（backendとbatchが共有）
├── backend/  … このモジュール（API）
└── batch/    … 日次売上集計・決済突合バッチ（Spring Batch）
```

## プロジェクト構成

パッケージ構成・命名規則・レイヤーごとの責務など詳細な設計方針は [`docs/`](docs/) 配下にまとまっている。特に構成の全体像は [`docs/01-package-structure.md`](docs/01-package-structure.md) を参照。

| ドキュメント | 内容 |
|---|---|
| [01-package-structure.md](docs/01-package-structure.md) | パッケージ構成 |
| [02-naming.md](docs/02-naming.md) | 命名規則 |
| [03-layer-responsibilities.md](docs/03-layer-responsibilities.md) | レイヤー責務 |
| [04-entity-design.md](docs/04-entity-design.md) | エンティティ設計 |
| [05-dto-design.md](docs/05-dto-design.md) | DTO設計 |
| [06-exception-handling.md](docs/06-exception-handling.md) | 例外処理 |
| [07-spring-security.md](docs/07-spring-security.md) | 認証・認可 |
| [08-testing.md](docs/08-testing.md) | テスト方針 |
| [09-database-flyway.md](docs/09-database-flyway.md) | DBマイグレーション |
| [10-formatting.md](docs/10-formatting.md) | フォーマット |
| [11-async-virtual-threads.md](docs/11-async-virtual-threads.md) | 非同期・仮想スレッド |
| [12-logging.md](docs/12-logging.md) | ロギング |
| [13-filter.md](docs/13-filter.md) | フィルター |
| [appendix-checklist.md](docs/appendix-checklist.md) | チェックリスト |

## CI/CD

```
GitHub push（backend/, core/, batch/ 配下の変更が対象）
  │
  ├─► GitHub Actions CI (.github/workflows/ci.yml、リポジトリルート)
  │     ├─ spotlessCheck（全モジュール共通）
  │     ├─ :backend:test（PostgreSQL/Redisサービスコンテナ使用）
  │     ├─ :batch:test
  │     └─ backend/batch それぞれの Dockerfile で image build（CI検証のみ、push はしない）
  │
  └─► main へのマージ後: AWS CodePipeline（Terraform管理: infrastructure/terraform）
        ├─ Source: GitHub (CodeStar Connections)
        ├─ Build: CodeBuild → Docker build（アプリ + Flyway） → ECR push
        ├─ Migrate: ECS Run Task（Flywayコンテナでマイグレーション実行、失敗時はデプロイ中断）
        └─ Deploy: ECS Fargate サービスのローリングアップデート
```
## terraform実行手順
### ステップ1: 土台（ネットワークとリポ）を最優先で作成
terraform apply -target=module.vpc -target=module.ecr

### ステップ2: 永続レイア（DB）の作成
terraform apply -target=module.rds

### ステップ3: 残り（ALB×2[backend/frontend], ECS, CodePipeline）をすべて作成
terraform apply

### dev環境のスリープモード（コスト削減）

使わない間は `destroy` せずに、`sleep_mode` を切り替えて時間課金のリソースだけを止められる。

```bash
cd infrastructure/terraform/envs/dev

# 寝かせる（NAT Gateway・ALB・WAF・Redisを削除し、ECSタスクを0、RDSを停止）
terraform apply -var="sleep_mode=true"

# 起こす（10〜15分ほどで元の構成に戻る）
terraform apply -var="sleep_mode=false"
```

`terraform.tfvars` に `sleep_mode = true` と書いておく運用でも構わない。

| リソース | スリープ中 |
|---|---|
| NAT Gateway / EIP | 削除（プライベートサブネットはVPC内通信のみ） |
| ALB / リスナー(backend・frontend) | 削除（ターゲットグループ・SG・証明書は残す） |
| WAF WebACL | 削除（ログバケットは残す） |
| ElastiCache Redis | 削除（中身のデータは消える） |
| ECSサービス(backend・frontend) | 残す（オートスケールのmin/maxを0にしてタスク数0） |
| RDS | 停止（データは残る。ストレージ料金のみ） |
| 日次バッチのスケジュール | 無効化 |
| RDS自動起動の検知・再停止 | 作成（スリープ中のみ） |
| VPC・ECR・IAM・CodePipeline・S3・アラーム等 | そのまま |

注意点

- RDSはAWSの仕様で、停止から7日経つと自動で起動する。スリープ中はこの自動起動（RDS-EVENT-0154）をEventBridgeで検知し、SSM Automationで起動完了を待ってから自動で停止し直す（起動〜停止の間の十数分だけ課金される）。
- スリープ中はRDSが停止しているため、RDSの設定変更（インスタンスクラス等）は適用できない。起こしてから変更すること。
- ALBは作り直しのたびにDNS名が変わる（EC2コンソールのロードバランサー画面で確認すること）。
- スリープ中にCodePipelineが動いた場合、デプロイは失敗する。
- 起こした後にアプリがRedisへ接続できない場合は、CodePipelineを再実行するか `aws ecs update-service --force-new-deployment` で再デプロイすること。

### CloudWatchアラーム（module.alarms）

`terraform.tfvars` の `alarm_notification_emails` にメールアドレスを設定しておくと、apply後にSNSトピック（`{project}-{env}-alarms`）へ以下のアラームが通知される（購読には各アドレスでの確認メール承認が必要）。

| アラーム | 内容 | 条件 |
|---|---|---|
| app-error-log | アプリログにERRORが出力 | 1件以上/1分 |
| ecs-running-count-zero | ECSサービスの起動中タスク数が0 | 2分連続 |
| ecs-cpu-high | ECSサービスのCPU使用率 | 90%以上（15分） |
| ecs-memory-high | ECSサービスのメモリ使用率 | 90%以上（15分） |
| alb-unhealthy-host | ALBのヘルスチェック失敗ターゲット | 1台以上/2分 |
| alb-target-5xx | ALB配下のアプリが返す5xx | 5件以上/5分 |
| rds-cpu-high | RDSのCPU使用率 | 90%以上（15分） |
| rds-connections-high | RDSのDatabaseConnections | 80以上（10分、`rds_database_connections_threshold`で調整可） |
| rds-storage-low | RDSの空きストレージ | 2GiB未満 |
| redis-cpu-high | ElastiCache RedisのEngineCPUUtilization | 90%以上（15分） |
| redis-evictions | ElastiCache Redisのメモリ逼迫によるEvictions | 1件以上/5分 |
| redis-freeable-memory-low | ElastiCache Redisの空きメモリ | 約50MB未満（15分、cache.t3.micro想定） |

定義は `infrastructure/terraform/modules/alarms/main.tf` を参照。

## 起動手順

`gradlew`はGradleマルチモジュール化（`core`/`backend`/`batch`）に伴いリポジトリルート（`ec-api/`）直下に移動した。以下の`./gradlew`はリポジトリルートから、それ以外（`.env`・`docker-compose.yml`関連）は`backend/`ディレクトリから実行する。

### 1. 環境変数ファイルの準備

```bash
# backend/ ディレクトリで
cp .env.example .env
# 必要に応じて POSTGRES_PASSWORD などを変更
```

### 2. DB・Redisの起動

```bash
# backend/ ディレクトリで
docker-compose up -d
```

### 3. アプリ起動（localプロファイル）

```bash
# リポジトリルートで
SPRING_PROFILES_ACTIVE=local SPRING_DATASOURCE_PASSWORD=changeme ./gradlew :backend:bootRun
```

起動時にFlywayが `src/main/resources/db/migration` のマイグレーションを自動適用してスキーマを構築する（`spring.jpa.hibernate.ddl-auto=validate` のためJPAはテーブルを作成しない）。`local`プロファイルでは併せて `src/main/resources/db/seed/R__init_data.sql` が適用され、商品100件・顧客50件・従業員50件（いずれもパスワードは `password`）が投入される。

> `R__init_data.sql` 内のコメントには `password123` と書かれているが誤りで、正しいパスワードは `password`。このファイルは Flyway の繰り返し実行マイグレーション（`R__`）のため、コメントを直すだけでもチェックサムが変わり、既存のローカル DB で再実行されて重複エラーになる。そのためファイル自体は直していない。

---

### Git フック（任意）

プッシュ前に自動チェックするフックを設定できます（リポジトリルートで実行）：

```bash
./gradlew :backend:spotlessInstallGitPrePushHook
```

---

## API エンドポイント

認証はロールベースのセッション認証（Spring Security + Spring Session Redis）。管理者向け（`ADMIN`/`PRODUCT_MANAGER`/`SALES`）は `/api/admin/**`・`/api/auth/**`、購入者向け（`CUSTOMER`）は `/api/customer/**`・`/api/orders/**` を利用する（詳細は [docs/07-spring-security.md](docs/07-spring-security.md)）。全エンドポイントの詳細な仕様はSwagger UIを参照。

### 管理者向け（admin）

| 機能 | ベースURL | 説明 |
|---|---|---|
| 認証 | `/api/auth` | ログイン / ログアウト |
| 商品 | `/api/admin/products` | 商品CRUD、`/{productId}/categories` でカテゴリ紐付け |
| カテゴリ | `/api/admin/categories` | カテゴリCRUD |
| 従業員 | `/api/admin/employees` | 従業員管理、ロール変更 |
| 顧客 | `/api/admin/customers` | 顧客参照・削除 |
| 注文 | `/api/admin/orders` | 全顧客の注文参照、ステータス更新 |

### 購入者向け（customer）

| 機能 | ベースURL | 説明 |
|---|---|---|
| 認証 | `/api/customer/auth` | ログイン / ログアウト |
| 商品 | `/api/customer/products` | 商品一覧・検索・詳細（認証不要） |
| カート | `/api/customer/cart` | カート参照・追加・数量更新・削除 |
| マイページ | `/api/customer/me` | 自分の情報参照、メール/パスワード変更 |
| 注文 | `/api/orders` | 注文一覧・詳細・作成・キャンセル |

---
## swagger
http://localhost:8080/swagger-ui/index.html （`local`プロファイルでは `/swagger-ui.html`）

## 動作確認（curl）

```bash
### 管理者ログイン (セッションクッキーを取得)
curl -v -c admin_cookies.txt -H "Content-Type: application/json" \
  -d '{"email":"satou@example.com","password":"password"}' \
  http://localhost:8080/api/auth/login

### 商品登録 (管理者、セッションクッキーを使用)
curl -s -b admin_cookies.txt -X POST http://localhost:8080/api/admin/products \
  -H "Content-Type: application/json" \
  -d '{"name":"ヘッドセット","description":"ノイズキャンセリング","price":15800,"stock":30}' | jq

# 商品更新 (楽観ロックのため version を含める必要がある)
PRODUCT_ID=1
VERSION=$(curl -s -b admin_cookies.txt http://localhost:8080/api/admin/products/${PRODUCT_ID} | jq -r .version)
curl -s -b admin_cookies.txt -X PUT http://localhost:8080/api/admin/products/${PRODUCT_ID} \
  -H "Content-Type: application/json" \
  -d '{
    "name":"更新された商品名",
    "description":"更新された説明",
    "price":12345,
    "stock":25,
    "version":'${VERSION}'
  }' | jq

### 購入者ログイン (セッションクッキーを取得)
curl -v -c customer_cookies.txt -H "Content-Type: application/json" \
  -d '{"email":"yamada@example.com","password":"password"}' \
  http://localhost:8080/api/customer/auth/login

# 商品一覧・検索 (認証不要, name/description/price でAND検索)
curl -s http://localhost:8080/api/customer/products | jq
curl -s "http://localhost:8080/api/customer/products?name=$(echo -n 'ワイヤレスマウス' | jq -sRr @uri)" | jq

# カートに追加 (購入者、セッションクッキーを使用)
curl -s -b customer_cookies.txt -X POST http://localhost:8080/api/customer/cart/items \
  -H "Content-Type: application/json" \
  -d '{"productId":2,"quantity":2}' | jq

# カート参照
curl -s -b customer_cookies.txt http://localhost:8080/api/customer/cart | jq

# 注文作成（在庫が自動減算される, 購入者、セッションクッキーを使用）
curl -s -b customer_cookies.txt -X POST http://localhost:8080/api/orders \
  -H "Content-Type: application/json" \
  -d '{
    "items": [
      {"productId": 3, "quantity": 2},
      {"productId": 5, "quantity": 3}
    ]
  }' | jq

# 注文キャンセル (状態遷移はアクションエンドポイント、楽観ロックのため version が必須)
ORDER_ID=1
ORDER_VERSION=$(curl -s -b customer_cookies.txt http://localhost:8080/api/orders/${ORDER_ID} | jq -r .version)
curl -s -b customer_cookies.txt -X POST "http://localhost:8080/api/orders/${ORDER_ID}/cancel?version=${ORDER_VERSION}" | jq
```
