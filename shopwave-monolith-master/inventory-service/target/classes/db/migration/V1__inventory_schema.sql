-- V1__inventory_schema.sql
-- inventory-service'in kendi veritabanı şeması.
-- Monolith'ten ayrılarak bağımsız bir PostgreSQL instance'ına taşındı.
--
-- LAB-6 NOTU:
--   Bu tablo artık shopwave-db'de değil, inventory-db'de yaşıyor.
--   product_id bir FK değil, sadece bir referans ID'si (cross-service FK olmaz).
--   Catalog servisi ürün sildiğinde buradaki kayıtlar etkilenmez →
--   bu tutarsızlık dağıtık sistemlerin doğasıdır.

CREATE TABLE inventory (
    id           BIGSERIAL PRIMARY KEY,
    product_id   BIGINT    NOT NULL UNIQUE,
    quantity     INT       NOT NULL DEFAULT 0,
    reserved     INT       NOT NULL DEFAULT 0,
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_quantity CHECK (quantity >= 0),
    CONSTRAINT chk_reserved CHECK (reserved >= 0),
    CONSTRAINT chk_reserved_lte_quantity CHECK (reserved <= quantity)
);

-- Monolith'teki seed data ile eşleşen başlangıç stok verileri
-- product_id 1-10, shopwave-db'deki ürünlerle aynı
INSERT INTO inventory (product_id, quantity, reserved) VALUES
    (1,  50,  0),
    (2,  200, 0),
    (3,  75,  0),
    (4,  40,  0),
    (5,  120, 0),
    (6,  30,  0),
    (7,  30,  0),
    (8,  15,  0),
    (9,  80,  0),
    (10, 100, 0);
