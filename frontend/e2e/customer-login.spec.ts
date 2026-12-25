import { test, expect, CUSTOMER, loginAsCustomer } from "./fixtures";

test.describe("顧客ログイン", () => {
  test("トップページからログイン画面へ遷移できる", async ({ page }) => {
    await page.goto("/");
    await expect(
      page.getByRole("heading", { name: "テックプラザ" }),
    ).toBeVisible();

    await page.getByRole("link", { name: "ユーザーログイン" }).click();

    await expect(page).toHaveURL(/\/login$/);
    await expect(page.getByRole("heading", { name: "ログイン" })).toBeVisible();
  });

  test("誤ったパスワードではエラーメッセージが表示され、画面に留まる", async ({
    page,
  }) => {
    await page.goto("/login");
    await page.getByLabel("メールアドレス").fill(CUSTOMER.email);
    await page.getByLabel("パスワード").fill("wrong-password");
    await page.getByRole("button", { name: "ログイン" }).click();

    await expect(
      page.getByText("メールアドレスまたはパスワードが正しくありません"),
    ).toBeVisible();
    await expect(page).toHaveURL(/\/login$/);
  });

  test("正しい認証情報でログインすると商品一覧へ遷移し、ログアウトできる", async ({
    page,
  }) => {
    await loginAsCustomer(page);

    await expect(page.getByRole("heading", { name: "商品一覧" })).toBeVisible();
    const nav = page.getByRole("navigation");
    await expect(nav.getByRole("button", { name: "ログアウト" })).toBeVisible();

    await nav.getByRole("button", { name: "ログアウト" }).click();

    await expect(page).toHaveURL(/\/login$/);
    await expect(nav.getByRole("link", { name: "ログイン" })).toBeVisible();
  });
});
