-- V2__remove_inventory_table.sql
--
-- LAB-6: Servis Ayrımı — Inventory tablosunu monolith DB'sinden kaldır.
--
-- Bu migration, inventory tablosunun artık inventory-service'in kendi
-- veritabanında (inventory-db) yaşadığını yansıtır.
--
-- ÖNEMLİ: Bu migration çalışmadan önce inventory verisi inventory-service
-- tarafından kendi DB'sine migrate edilmiş olmalıdır.
-- inventory-service/src/main/resources/db/migration/V1__inventory_schema.sql
-- bu görevi üstlenir (seed data dahil).
--
-- Cross-service FK'ler dağıtık mimaride kullanılamaz:
--   products(id) → inventory(product_id) ilişkisi artık sadece uygulama
--   katmanında koordine edilir. Bu dağıtık sistemlerin temel trade-off'udur.

DROP TABLE IF EXISTS inventory;
