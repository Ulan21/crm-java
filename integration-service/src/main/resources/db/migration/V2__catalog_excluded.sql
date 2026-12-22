-- Позиции 1С, которые менеджеры убрали из каталога (как price_excluded в боевой CRM).
-- В снимок каталога они не попадают, поэтому CRM держит их снятыми с продажи и после следующего обмена.
CREATE TABLE catalog_excluded (
    guid        VARCHAR(36)  PRIMARY KEY,
    manager_id  BIGINT,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
