// E2Eテスト用のモックAPIサーバー。
// 商品一覧・詳細は Next.js のサーバーコンポーネントから fetch されるため、
// Playwright の page.route() ではブラウザ外の通信を差し替えられない。
// そこでバックエンド(Spring Boot)の代わりにこのサーバーを立て、
// NEXT_PUBLIC_API_BASE_URL をここへ向けてブラウザ操作のテストを行う。
//
// 状態はメモリ上に持ち、テストごとに POST /__reset で初期化する。
import http from "node:http";

const PORT = Number(process.env.MOCK_API_PORT ?? 3101);
const ALLOWED_ORIGIN =
  process.env.MOCK_API_ALLOWED_ORIGIN ?? "http://localhost:3100";

const CUSTOMER = { email: "customer@example.com", password: "password" };
const ADMIN = { email: "admin@example.com", password: "password" };

const CUSTOMER_COOKIE = "e2e_customer_session";
const ADMIN_COOKIE = "e2e_admin_session";

const PRODUCTS = [
  {
    id: 1,
    name: "ワイヤレスイヤホン",
    description: "ノイズキャンセリング対応のワイヤレスイヤホン",
    price: 12800,
    stock: 10,
    imageUrl: null,
  },
  {
    id: 2,
    name: "スマートウォッチ",
    description: "心拍数・睡眠を計測できるスマートウォッチ",
    price: 24800,
    stock: 3,
    imageUrl: null,
  },
];

const SHIPPING_ADDRESS = {
  id: 1,
  recipientName: "山田 太郎",
  postalCode: "1000001",
  prefecture: "東京都",
  city: "千代田区",
  addressLine1: "千代田1-1",
  addressLine2: null,
  phoneNumber: "0312345678",
  isDefault: true,
  version: 0,
};

let cart;
function reset() {
  cart = new Map(); // productId -> { quantity, version }
}
reset();

function cartItemResponse(productId) {
  const product = PRODUCTS.find((p) => p.id === productId);
  const { quantity, version } = cart.get(productId);
  return {
    id: productId,
    productId,
    productName: product.name,
    unitPrice: product.price,
    quantity,
    subtotal: product.price * quantity,
    version,
  };
}

function parseCookies(req) {
  return Object.fromEntries(
    (req.headers.cookie ?? "")
      .split(";")
      .map((c) => c.trim().split("="))
      .filter(([k]) => k),
  );
}

async function readJson(req) {
  let body = "";
  for await (const chunk of req) body += chunk;
  return body ? JSON.parse(body) : {};
}

function send(res, status, body, headers = {}) {
  res.writeHead(status, {
    ...(body !== undefined ? { "Content-Type": "application/json" } : {}),
    ...headers,
  });
  res.end(body !== undefined ? JSON.stringify(body) : undefined);
}

const unauthorized = (res) =>
  send(res, 401, { code: "UNAUTHORIZED", message: "Unauthorized" });

async function handle(req, res) {
  const url = new URL(req.url, `http://localhost:${PORT}`);
  const path = url.pathname;
  const method = req.method;
  const cookies = parseCookies(req);
  const isCustomer = cookies[CUSTOMER_COOKIE] === "1";

  if (method === "POST" && path === "/__reset") {
    reset();
    return send(res, 204);
  }

  // --- 顧客認証 ---
  if (method === "POST" && path === "/api/customer/auth/login") {
    const { email, password } = await readJson(req);
    if (email === CUSTOMER.email && password === CUSTOMER.password) {
      return send(
        res,
        200,
        { message: "ok" },
        {
          "Set-Cookie": `${CUSTOMER_COOKIE}=1; Path=/; HttpOnly; SameSite=Lax`,
        },
      );
    }
    return send(res, 401, {
      code: "AUTHENTICATION_FAILED",
      message: "Authentication failed",
    });
  }
  if (method === "POST" && path === "/api/customer/auth/logout") {
    return send(res, 204, undefined, {
      "Set-Cookie": `${CUSTOMER_COOKIE}=; Path=/; Max-Age=0`,
    });
  }
  if (method === "GET" && path === "/api/customer/me") {
    if (!isCustomer) return unauthorized(res);
    return send(res, 200, {
      id: 1,
      email: CUSTOMER.email,
      lastName: "山田",
      firstName: "太郎",
      version: 0,
    });
  }

  // --- 管理者認証 ---
  if (method === "POST" && path === "/api/auth/login") {
    const { email, password } = await readJson(req);
    if (email === ADMIN.email && password === ADMIN.password) {
      return send(
        res,
        200,
        { message: "ok" },
        {
          "Set-Cookie": `${ADMIN_COOKIE}=1; Path=/; HttpOnly; SameSite=Lax`,
        },
      );
    }
    return send(res, 401, {
      code: "AUTHENTICATION_FAILED",
      message: "Authentication failed",
    });
  }
  if (method === "POST" && path === "/api/auth/logout") {
    return send(res, 204, undefined, {
      "Set-Cookie": `${ADMIN_COOKIE}=; Path=/; Max-Age=0`,
    });
  }

  // --- 商品(未ログインでも閲覧可) ---
  if (method === "GET" && path === "/api/customer/products") {
    return send(res, 200, PRODUCTS);
  }
  let m = path.match(/^\/api\/customer\/products\/(\d+)$/);
  if (method === "GET" && m) {
    const product = PRODUCTS.find((p) => p.id === Number(m[1]));
    if (!product)
      return send(res, 404, { code: "NOT_FOUND", message: "Not found" });
    return send(res, 200, product);
  }
  m = path.match(/^\/api\/customer\/products\/(\d+)\/reviews$/);
  if (method === "GET" && m) {
    return send(res, 200, {
      reviews: {
        content: [],
        page: 0,
        size: 10,
        totalElements: 0,
        totalPages: 0,
      },
      summary: { averageRating: 0, reviewCount: 0 },
    });
  }
  m = path.match(/^\/api\/customer\/wishlist\/items\/(\d+)$/);
  if (method === "GET" && m) {
    if (!isCustomer) return unauthorized(res);
    return send(res, 404, { code: "NOT_FOUND", message: "Not found" });
  }

  // --- ここから先はログイン必須 ---
  if (path.startsWith("/api/customer/") && !isCustomer)
    return unauthorized(res);

  if (method === "GET" && path === "/api/customer/cart") {
    return send(res, 200, [...cart.keys()].map(cartItemResponse));
  }
  if (method === "POST" && path === "/api/customer/cart/items") {
    const { productId, quantity } = await readJson(req);
    const current = cart.get(productId);
    cart.set(productId, {
      quantity: (current?.quantity ?? 0) + quantity,
      version: (current?.version ?? -1) + 1,
    });
    return send(res, 200, cartItemResponse(productId));
  }
  m = path.match(/^\/api\/customer\/cart\/items\/(\d+)$/);
  if (m) {
    const productId = Number(m[1]);
    if (!cart.has(productId))
      return send(res, 404, { code: "NOT_FOUND", message: "Not found" });
    if (method === "PATCH") {
      const { quantity } = await readJson(req);
      const current = cart.get(productId);
      cart.set(productId, { quantity, version: current.version + 1 });
      return send(res, 200, cartItemResponse(productId));
    }
    if (method === "DELETE") {
      cart.delete(productId);
      return send(res, 204);
    }
  }
  if (method === "GET" && path === "/api/customer/shipping-addresses") {
    return send(res, 200, [SHIPPING_ADDRESS]);
  }

  return send(res, 404, {
    code: "NOT_FOUND",
    message: `No mock for ${method} ${path}`,
  });
}

const server = http.createServer((req, res) => {
  res.setHeader("Access-Control-Allow-Origin", ALLOWED_ORIGIN);
  res.setHeader("Access-Control-Allow-Credentials", "true");
  res.setHeader(
    "Access-Control-Allow-Methods",
    "GET,POST,PATCH,PUT,DELETE,OPTIONS",
  );
  res.setHeader("Access-Control-Allow-Headers", "Content-Type");
  if (req.method === "OPTIONS") {
    res.writeHead(204);
    return res.end();
  }
  handle(req, res).catch((err) => {
    console.error(err);
    send(res, 500, { code: "INTERNAL_ERROR", message: String(err) });
  });
});

server.listen(PORT, () => {
  console.log(`mock api listening on http://localhost:${PORT}`);
});
