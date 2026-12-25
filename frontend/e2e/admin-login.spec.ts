import { test, expect, ADMIN } from "./fixtures";

test.describe("管理者ログイン", () => {
  test("ログインすると管理画面が表示される", async ({ page }) => {
    await page.goto("/admin/login");
    await expect(
      page.getByRole("heading", { name: "管理者ログイン" }),
    ).toBeVisible();

    await page.getByLabel("メールアドレス").fill(ADMIN.email);
    await page.getByLabel("パスワード").fill(ADMIN.password);
    await page.getByRole("button", { name: "ログイン" }).click();

    await expect(page).toHaveURL(/\/admin$/);
    await expect(page.getByRole("heading", { name: "管理画面" })).toBeVisible();
    await expect(
      page.getByRole("link", { name: "テックプラザ管理" }),
    ).toBeVisible();
  });

  test("顧客のアカウントでは管理画面にログインできない", async ({ page }) => {
    await page.goto("/admin/login");
    await page.getByLabel("メールアドレス").fill("customer@example.com");
    await page.getByLabel("パスワード").fill("password");
    await page.getByRole("button", { name: "ログイン" }).click();

    await expect(
      page.getByText("メールアドレスまたはパスワードが正しくありません"),
    ).toBeVisible();
    await expect(page).toHaveURL(/\/admin\/login$/);
  });
});
