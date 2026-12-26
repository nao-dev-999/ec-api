import { test, expect, loginAsAdmin } from "./fixtures";

test.describe("管理画面の商品管理と顧客画面への反映", () => {
  test("商品を登録すると顧客の商品一覧・詳細に表示される", async ({ page }) => {
    await loginAsAdmin(page);
    await page.goto("/admin/products/new");

    await page.getByLabel("商品名").fill("E2Eテスト用キーボード");
    await page.getByLabel("説明").fill("静音タイプ");
    await page.getByLabel("価格").fill("9800");
    await page.getByLabel("在庫数").fill("7");
    await page.getByRole("button", { name: "作成" }).click();

    await expect(page.getByText("商品を作成しました")).toBeVisible();
    await expect(page).toHaveURL(/\/admin\/products\/\d+$/);
    const productId = page.url().match(/(\d+)$/)![1];

    await page.goto("/products");
    await page.getByRole("link", { name: "E2Eテスト用キーボード" }).click();
    await expect(page).toHaveURL(new RegExp(`/products/${productId}$`));
    await expect(page.getByText("¥9800")).toBeVisible();
    await expect(page.getByText("在庫: 7")).toBeVisible();
  });

  test("価格を更新すると顧客の商品詳細に反映され、削除すると見えなくなる", async ({
    page,
  }) => {
    await loginAsAdmin(page);
    await page.goto("/admin/products/2");
    await expect(page.getByLabel("価格")).toHaveValue("24800");

    await page.getByLabel("価格").fill("19800");
    await page.getByRole("button", { name: "更新" }).click();
    await expect(page.getByText("商品を更新しました")).toBeVisible();

    await page.goto("/products/2");
    await expect(page.getByText("¥19800")).toBeVisible();

    // 一覧から削除する
    await page.goto("/admin/products");
    const card = page
      .getByRole("listitem")
      .filter({ hasText: "スマートウォッチ" });
    await card.getByTitle("削除").click();
    // 確認モーダル（見出しの親要素）の「削除」を押す
    await page
      .getByRole("heading", { name: "商品を削除しますか？" })
      .locator("..")
      .getByRole("button", { name: "削除" })
      .click();
    await expect(
      page.getByText("「スマートウォッチ」を削除しました"),
    ).toBeVisible();

    const res = await page.goto("/products/2");
    expect(res?.status()).toBe(404);
    await page.goto("/products");
    await expect(page.getByText("スマートウォッチ")).toHaveCount(0);
  });

  test("未ログインで管理画面の商品一覧を開くと管理者ログイン画面へ遷移する", async ({
    page,
  }) => {
    await page.goto("/admin/products");
    await expect(page).toHaveURL(/\/admin\/login$/);
  });
});
