import { test, expect } from "@playwright/test";

// 商品一覧 API はページ形式（{content, page, totalPages, ...}）で返す。frontend がその形を読めていること、
// ページ送りで次のページへ進めることを本物の backend で確かめる（seed.sql の商品は計22件、1ページ20件）。
test("未ログインでも商品一覧が表示され、ページ送りで2ページ目に進める", async ({
  page,
}) => {
  await page.goto("/products");

  await expect(page.getByRole("heading", { name: "商品一覧" })).toBeVisible();
  await expect(
    page.getByRole("link", { name: "E2Eスマートウォッチ" }),
  ).toBeVisible();
  const pager = page.getByRole("navigation", { name: "ページ送り" });
  await expect(pager).toContainText("1 / 2");

  await pager.getByRole("link", { name: "次へ" }).click();

  await expect(page).toHaveURL(/\/products\?page=2$/);
  await expect(pager).toContainText("2 / 2");
  await expect(page.getByRole("link", { name: "ZZ補充商品20" })).toBeVisible();
  await expect(
    page.getByRole("link", { name: "E2Eスマートウォッチ" }),
  ).toHaveCount(0);
});
