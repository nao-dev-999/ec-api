import { afterEach, describe, expect, it, vi } from "vitest";
import { getAdminProducts } from "./adminProducts";

function pageResponse(page: number, totalPages: number, ids: number[]) {
  return {
    ok: true,
    status: 200,
    text: async () => "",
    json: async () => ({
      content: ids.map((id) => ({ id, name: `商品${id}` })),
      page,
      size: 100,
      totalElements: 250,
      totalPages,
    }),
  };
}

describe("getAdminProducts", () => {
  afterEach(() => {
    vi.unstubAllGlobals();
  });

  it("ページ形式のレスポンスを最後のページまで取得して1つの配列にする", async () => {
    const fetchMock = vi.fn((url: string) => {
      const page = Number(new URL(url).searchParams.get("page"));
      return Promise.resolve(pageResponse(page, 3, [page * 100 + 1]));
    });
    vi.stubGlobal("fetch", fetchMock);

    const products = await getAdminProducts();

    expect(products.map((p) => p.id)).toEqual([1, 101, 201]);
    expect(fetchMock).toHaveBeenCalledTimes(3);
    expect(fetchMock.mock.calls.map(([url]) => url)).toEqual([
      expect.stringContaining("/api/admin/products?page=0&size=100"),
      expect.stringContaining("/api/admin/products?page=1&size=100"),
      expect.stringContaining("/api/admin/products?page=2&size=100"),
    ]);
  });

  it("1ページで収まるときは1回だけ取得する", async () => {
    const fetchMock = vi.fn(() => Promise.resolve(pageResponse(0, 1, [1, 2])));
    vi.stubGlobal("fetch", fetchMock);

    await expect(getAdminProducts()).resolves.toHaveLength(2);
    expect(fetchMock).toHaveBeenCalledTimes(1);
  });
});
