import { test, expect, loginAsCustomer } from "./fixtures";

test.describe("商品閲覧とカート", () => {
  test("未ログインでも商品一覧・商品詳細を閲覧できる", async ({ page }) => {
    await page.goto("/products");

    await expect(page.getByRole("heading", { name: "商品一覧" })).toBeVisible();
    await expect(page.getByText("ワイヤレスイヤホン")).toBeVisible();
    await expect(page.getByText("スマートウォッチ")).toBeVisible();

    await page.getByRole("link", { name: "スマートウォッチ" }).click();

    await expect(page).toHaveURL(/\/products\/2$/);
    await expect(
      page.getByRole("heading", { name: "スマートウォッチ" }),
    ).toBeVisible();
    await expect(page.getByText("¥24800")).toBeVisible();
    await expect(page.getByText("在庫: 3")).toBeVisible();
  });

  test("存在しない商品は Not Found 画面になる", async ({ page }) => {
    const res = await page.goto("/products/999");
    expect(res?.status()).toBe(404);
  });

  test("未ログインでカートに追加しようとするとログイン画面へ遷移する", async ({
    page,
  }) => {
    await page.goto("/products/1");
    await page.getByRole("button", { name: "カートに追加" }).click();

    await expect(page).toHaveURL(/\/login$/);
  });

  test("ログイン後、商品をカートに追加して数量変更・削除できる", async ({
    page,
  }) => {
    await loginAsCustomer(page);

    // 商品詳細から数量2でカートに追加
    await page.getByRole("link", { name: "ワイヤレスイヤホン" }).click();
    await expect(page).toHaveURL(/\/products\/1$/);
    await page.getByLabel("数量:").fill("2");
    await page.getByRole("button", { name: "カートに追加" }).click();
    await expect(page.getByText("カートに追加しました")).toBeVisible();

    // カート画面で内容と合計金額を確認
    await page
      .getByRole("navigation")
      .getByRole("link", { name: "カート" })
      .click();
    await expect(page).toHaveURL(/\/cart$/);
    await expect(page.getByRole("heading", { name: "カート" })).toBeVisible();
    const item = page.getByRole("listitem").filter({
      hasText: "ワイヤレスイヤホン",
    });
    await expect(item.getByRole("spinbutton")).toHaveValue("2");
    await expect(item.getByText("¥25600")).toBeVisible();
    await expect(page.getByText("合計:")).toContainText("¥25600");
    await expect(page.getByLabel("配送先:")).toContainText("山田 太郎 様");

    // 数量を3に変更すると小計・合計が更新される
    await item.getByRole("spinbutton").fill("3");
    await expect(item.getByText("¥38400")).toBeVisible();
    await expect(page.getByText("合計:")).toContainText("¥38400");

    // 削除するとカートが空になる
    await item.getByRole("button", { name: "削除" }).click();
    await expect(page.getByText("カートは空です")).toBeVisible();
  });
});
