-- システム E2E のテストデータ。global-setup.ts が全テーブルを TRUNCATE してから流す。
-- パスワードはすべて password（ハッシュは backend の db/seed/R__init_data.sql と同じ）。
INSERT INTO employee (id, email, password, role, last_name, first_name) VALUES
  (1, 'e2e-admin@example.com', '$2a$12$G/dnQti1mJvpiRQTH9SX7eLZf3kWGMQOwyiOIR7.Dp8ZncKTK2lsK', 'ADMIN', '管理', '太郎'),
  (2, 'e2e-sales@example.com', '$2a$12$G/dnQti1mJvpiRQTH9SX7eLZf3kWGMQOwyiOIR7.Dp8ZncKTK2lsK', 'SALES', '営業', '次郎');

INSERT INTO customer (id, email, password, last_name, first_name) VALUES
  (1, 'e2e-customer@example.com', '$2a$12$G/dnQti1mJvpiRQTH9SX7eLZf3kWGMQOwyiOIR7.Dp8ZncKTK2lsK', '山田', '太郎');

INSERT INTO shipping_address (id, customer_id, recipient_name, postal_code, prefecture, city, address_line1, phone_number, is_default) VALUES
  (1, 1, '山田 太郎', '100-0001', '東京都', '千代田区', '千代田1-1', '03-1234-5678', true);

INSERT INTO product (id, name, description, price, stock) VALUES
  (1, 'E2Eワイヤレスイヤホン', 'ノイズキャンセリング対応', 12800, 10),
  (2, 'E2Eスマートウォッチ', '心拍数・睡眠を計測', 24800, 3);

INSERT INTO coupon (id, code, discount_amount, usage_limit, usage_count, active) VALUES
  (1, 'E2E-500OFF', 500, 100, 0, true);

SELECT setval('employee_id_seq', 100);
SELECT setval('customer_id_seq', 100);
SELECT setval('shipping_address_id_seq', 100);
SELECT setval('product_id_seq', 100);
SELECT setval('coupon_id_seq', 100);
