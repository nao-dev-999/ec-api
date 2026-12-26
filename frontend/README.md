# EC サイト フロントエンド

Next.js (App Router) + TypeScript で実装した EC サイトのフロントエンドです。バックエンド API(`backend/`、Spring Boot)を呼び出して動作します。

## 技術スタック

- [Next.js](https://nextjs.org) 16 (App Router)
- React 19 / TypeScript 5
- [openapi-typescript](https://openapi-ts.dev/) — バックエンドの OpenAPI 定義から API 型を自動生成

## セットアップ

1. 依存関係をインストールします。

   ```bash
   npm install
   ```

2. 環境変数を設定します(`.env.local.example` をコピー)。

   ```bash
   cp .env.local.example .env.local
   ```

   | 変数                       | 説明                          | デフォルト              |
   | -------------------------- | ----------------------------- | ----------------------- |
   | `NEXT_PUBLIC_API_BASE_URL` | バックエンド API のベース URL | `http://localhost:8080` |

3. バックエンド API を起動した上で、開発サーバーを起動します。

   ```bash
   npm run dev
   ```

   [http://localhost:3000](http://localhost:3000) をブラウザで開きます。

## npm スクリプト

| コマンド                     | 説明                                                |
| ---------------------------- | --------------------------------------------------- |
| `npm run dev`                | 開発サーバーを起動                                  |
| `npm run build`              | 本番ビルド                                          |
| `npm run start`              | 本番ビルドを起動                                    |
| `npm run lint`               | ESLint を実行                                       |
| `npm run format`             | Prettier で全ファイルを整形                         |
| `npm run format:check`       | 整形されているかチェック(CI 向け・ファイル変更なし) |
| `npm run generate:api-types` | OpenAPI 定義から `src/lib/api/schema.d.ts` を再生成 |
| `npm test`                   | ユニットテスト(Vitest)を実行                        |
| `npm run test:e2e`           | E2E テスト(Playwright)を実行                        |
| `npm run test:e2e:ui`        | E2E テストを Playwright UI モードで実行             |

`generate:api-types` はバックエンド起動中に実行します(既定で `http://localhost:8080/v3/api-docs` を参照。`API_DOCS_URL` で変更可)。バックエンドの API を変更したら再生成してください。

## E2E テスト(Playwright)

`e2e/` 配下に Playwright によるブラウザ操作のテストがあります。

```bash
# 初回のみ: テスト用ブラウザをインストール
npx playwright install chromium

npm run test:e2e
```

- バックエンドは不要です。`playwright.config.ts` の `webServer` で次の2つを自動起動します。
  - `e2e/mock-api/server.mjs` — バックエンド API のモック(ポート 3101)。商品・ログイン・カート等をメモリ上で再現します。
  - `next dev --port 3100` — `NEXT_PUBLIC_API_BASE_URL` をモック API に向けたフロントエンド。
- 商品一覧・詳細はサーバーコンポーネントから API を呼ぶため、`page.route()` ではなくモックサーバー方式にしています。
- モック API の状態はテストごとに `POST /__reset` で初期化されます(`e2e/fixtures.ts`)。状態を共有するため直列実行です。
- テスト用アカウント: 顧客 `customer@example.com` / `password`、管理者 `admin@example.com` / `password`。
- 新しい画面をテストするときは、その画面が呼ぶ API を `e2e/mock-api/server.mjs` に追加してください。
- CI では PR ごとには実行せず、毎日 03:00 JST に `.github/workflows/e2e-nightly.yml` で実行します。ブランチで確かめたいときは Actions 画面から手動実行(Run workflow)できます。

### システム E2E

`e2e-system/` 配下は、モックを使わず本物のバックエンドにつないで動かすテストです。Docker と JDK 25 が必要です。

```bash
# リポジトリルートで: バックエンドの jar を作る
./gradlew :backend:bootJar

# frontend/ で
npm run test:e2e:system
```

- `playwright.system.config.ts` の `webServer` が、PostgreSQL・Redis(`e2e-system/docker-compose.yml`、ポート 55432・56379)、バックエンド(ポート 8180)、`next build` したフロントエンド(ポート 3200)を起動します。
- 実行の最初に DB と Redis を空にし、`e2e-system/seed.sql` を入れます(`e2e-system/global-setup.ts`)。
- テスト用アカウント: 顧客 `e2e-customer@example.com`、従業員 `e2e-admin@example.com`(ADMIN)・`e2e-sales@example.com`(SALES)。パスワードはすべて `password`。
- CI では `e2e-nightly.yml` の `system-e2e` ジョブで夜間に実行します。

| ファイル                     | 内容                                                      |
| ---------------------------- | --------------------------------------------------------- |
| `e2e/customer-login.spec.ts` | トップ→ログイン画面遷移、ログイン失敗/成功、ログアウト    |
| `e2e/shopping.spec.ts`       | 商品一覧・詳細、404、未ログイン時のカート追加、カート操作 |
| `e2e/admin-login.spec.ts`    | 管理者ログイン成功/失敗                                   |

## 画面構成

顧客向けと管理者向け(`/admin` 配下)の2系統に分かれています。`src/app/` のディレクトリ構成がそのまま URL になります。

### 顧客向け

| パス             | 画面                                                     |
| ---------------- | -------------------------------------------------------- |
| `/`              | トップページ(ユーザーログイン・管理者ログインへのリンク) |
| `/login`         | 顧客ログイン                                             |
| `/products`      | 商品一覧                                                 |
| `/products/[id]` | 商品詳細(「カートに追加」ボタン付き)                     |
| `/cart`          | カート                                                   |
| `/orders`        | 注文履歴                                                 |
| `/orders/[id]`   | 注文詳細                                                 |
| `/mypage`        | マイページ                                               |

### 管理者向け

| パス                                 | 画面                           |
| ------------------------------------ | ------------------------------ |
| `/admin/login`                       | 管理者ログイン                 |
| `/admin`                             | 管理トップ                     |
| `/admin/products`、`/new`、`/[id]`   | 商品管理(一覧・登録・編集)     |
| `/admin/categories`、`/new`、`/[id]` | カテゴリ管理(一覧・登録・編集) |
| `/admin/customers`、`/[id]`          | 顧客管理(一覧・詳細)           |
| `/admin/employees`、`/new`、`/[id]`  | 従業員管理(一覧・登録・編集)   |
| `/admin/orders`、`/[id]`             | 注文管理(一覧・詳細)           |

管理画面は `src/app/admin/layout.tsx` の共通レイアウトで囲まれており、上部ナビ(管理トップ/商品管理/カテゴリ管理/顧客管理/従業員管理/注文管理/ログアウト)が表示されます。`/admin/login` のみナビなしで表示されます。

## ディレクトリ構成

```
src/
├── app/            # App Router のページ(顧客向け + admin/ 配下に管理画面)
└── lib/api/        # バックエンド API クライアント
    ├── client.ts   # fetch ラッパー(apiFetch / ApiError)
    ├── schema.d.ts # OpenAPI から自動生成した型定義(手動編集しない)
    ├── auth.ts / customerAuth.ts   # 管理者 / 顧客の認証
    ├── products.ts / cart.ts / orders.ts / me.ts  # 顧客向け API
    └── admin*.ts   # 管理者向け API(商品・カテゴリ・注文・顧客・従業員)
```

## API 通信

- すべてのリクエストは `src/lib/api/client.ts` の `apiFetch` を経由します。
- 認証は Cookie ベースのセッションで、`credentials: "include"` を付けて送信します(管理者: `/api/auth/*`、顧客: `/api/customer/auth/*`)。
- エラー時は `ApiError`(HTTP ステータス + レスポンスボディ)が throw されます。

## デプロイ(CI/CD)

```
GitHub push（frontend/ 配下の変更が対象）
  │
  ├─► GitHub Actions CI (.github/workflows/ci.yml、リポジトリルート)
  │     ├─ lint / format:check / test / build
  │     └─ Dockerfile で image build（CI検証のみ、push はしない）
  │
  └─► タグ "frontend-${env}-vX.Y.Z" push後: AWS CodePipeline（Terraform管理: infrastructure/terraform）
        ├─ Source: GitHub (CodeStar Connections)
        ├─ Build: CodeBuild → Next.js Docker build → ECR push
        │    ※ NEXT_PUBLIC_API_BASE_URL はクライアントバンドルにビルド時に埋め込まれるため、
        │      CodeBuild の環境変数(backend ALB の公開URL)からビルド引数として渡す
        └─ Deploy: ECS Fargate サービスのローリングアップデート(backend とは別の ALB・ECS サービス)
```

- `Dockerfile`: `next.config.ts` の `output: "standalone"` を前提にした multi-stage build(`node:22-alpine`)。ビルドステージで `NEXT_PUBLIC_API_BASE_URL` を ARG として受け取る。
- backend 側は `APP_CORS_ALLOWED_ORIGINS`(デフォルト `http://localhost:3000`)で frontend の公開URLを許可オリジンに加える必要がある(`infrastructure/terraform/modules/ecs` が自動で設定)。
- backend・frontend それぞれ別ドメイン(別ALB)でホストする構成のため、Cookie の `SameSite=Lax` 設定上、本番運用では同一ドメインの別サブドメイン(例: `app.example.com` / `api.example.com`)に揃える必要がある。現時点ではドメイン未取得のため両ALBとも自己署名証明書を使っており、この制約の解消は今後の対応。
