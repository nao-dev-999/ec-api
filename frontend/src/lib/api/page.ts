/**
 * バックエンドのページ形式のレスポンス（`PageResponse<T>`: controller/common/dto/PageResponse.java）。
 *
 * NOTE: 商品一覧 API は配列からこの形に変わったが、schema.d.ts はまだ再生成前のため配列のままになっている。
 * `npm run generate:api-types` 実行後は `components["schemas"]["PageResponse..."]` に置き換えられる（形は同一）。
 */
export type Page<T> = {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
};
