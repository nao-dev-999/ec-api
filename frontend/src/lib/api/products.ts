import { apiFetch } from "./client";
import type { components } from "./schema.d.ts";
import type { Page } from "./page";

/**
 * NOTE: imageUrl はバックエンドに追加済みだが、schema.d.ts はまだ再生成前のため
 * 交差型で補っている。`npm run generate:api-types` 実行後は生成された型に
 * 直接含まれるはずなので、この交差型は不要になる（形は同一）。
 */
export type Product = components["schemas"]["ProductResponse"] & {
  imageUrl?: string | null;
};

export type ProductSearchParams = {
  name?: string;
  description?: string;
  price?: number;
  /** 0 始まりのページ番号 */
  page?: number;
  size?: number;
};

export type ProductPage = Page<Product>;

export function getProducts(
  params?: ProductSearchParams,
): Promise<ProductPage> {
  const query = new URLSearchParams();
  if (params?.name) query.set("name", params.name);
  if (params?.description) query.set("description", params.description);
  if (params?.price !== undefined) query.set("price", String(params.price));
  if (params?.page !== undefined) query.set("page", String(params.page));
  if (params?.size !== undefined) query.set("size", String(params.size));

  const qs = query.toString();
  return apiFetch<ProductPage>(`/api/customer/products${qs ? `?${qs}` : ""}`);
}

export function getProduct(id: number): Promise<Product> {
  return apiFetch<Product>(`/api/customer/products/${id}`);
}
