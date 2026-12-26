import { test, expect } from "@playwright/test";
import { loginAsEmployee } from "./helpers";

// 管理者が商品を登録・更新すると、顧客の画面（Next.js のサーバーコンポーネントがバックエンドから取得）に反映される。
test("管理者が登録・更新した商品が顧客の画面に反映される", async ({ page }) => {
  const name = `E2E新商品-${Date.now()}`;
  await loginAsEmployee(page);

  await page.goto("/admin/products/new");
  await page.getByLabel("商品名").fill(name);
  await page.getByLabel("説明").fill("システムE2Eで登録");
  await page.getByLabel("価格").fill("9800");
  await page.getByLabel("在庫数").fill("7");
  await page.getByRole("button", { name: "作成" }).click();
  await expect(page.getByText("商品を作成しました")).toBeVisible();
  await expect(page).toHaveURL(/\/admin\/products\/\d+$/);
  const productId = page.url().match(/(\d+)$/)![1];

  // 顧客の一覧・詳細に出る（未ログインの別コンテキストで確かめる）
  const customer = await page.context().browser()!.newPage();
  await customer.goto("/products");
  await customer.getByRole("link", { name }).click();
  await expect(customer).toHaveURL(new RegExp(`/products/${productId}$`));
  await expect(customer.getByText("¥9800")).toBeVisible();

  // 価格を更新する
  await page.getByLabel("価格").fill("8800");
  await page.getByRole("button", { name: "更新" }).click();
  await expect(page.getByText("商品を更新しました")).toBeVisible();

  // 更新時の @CacheEvict は Redis で非同期に実行されるため、反映を少し待つ
  await expect(async () => {
    await customer.reload();
    await expect(customer.getByText("¥8800")).toBeVisible({ timeout: 1_000 });
  }).toPass({ timeout: 15_000 });
  await customer.close();
});
