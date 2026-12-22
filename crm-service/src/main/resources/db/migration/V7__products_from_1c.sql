-- Каталог из 1С: товар связан с номенклатурой по её Ref_Key (GUID). Ручные товары external_id не имеют.
ALTER TABLE products
    ADD COLUMN external_id  VARCHAR(36) UNIQUE,
    ADD COLUMN group_name   VARCHAR(255),
    -- остаток по складам Алматы (Братская + Промбаза) из бухрегистра 1С; null — остаток неизвестен
    ADD COLUMN stock_qty    NUMERIC(18, 3),
    ADD COLUMN stock_at     TIMESTAMPTZ;

-- остаток в историю версий не пишем (меняется каждые 10 минут), а связь с 1С и группу — пишем
ALTER TABLE products_aud
    ADD COLUMN external_id  VARCHAR(36),
    ADD COLUMN group_name   VARCHAR(255);

CREATE INDEX idx_products_group ON products (group_name);
