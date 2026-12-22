-- Своя база сервиса обмена: журнал запусков и курсоры сверки с сайтом.

-- Каждый запуск обмена: когда, что, сколько, чем кончился — видно в CRM и в Grafana
CREATE TABLE sync_runs (
    id           BIGSERIAL PRIMARY KEY,
    kind         VARCHAR(32)  NOT NULL,     -- ONEC_CATALOG, ONEC_STOCK, SITE_RECONCILE, SITE_ORDER, SITE_FORM
    trigger      VARCHAR(16)  NOT NULL,     -- SCHEDULE, MANUAL, WEBHOOK
    started_at   TIMESTAMPTZ  NOT NULL,
    finished_at  TIMESTAMPTZ,
    status       VARCHAR(16)  NOT NULL,     -- RUNNING, OK, FAILED
    stats        JSONB,
    error        VARCHAR(2000)
);
CREATE INDEX idx_sync_runs_recent ON sync_runs (started_at DESC);

-- До какого id Битрикса уже дошли: сверка забирает только новое (как MAX(bitrix_order_id) в CRM)
CREATE TABLE site_cursor (
    kind     VARCHAR(16) PRIMARY KEY,       -- ORDER, FORM
    last_id  BIGINT      NOT NULL
);
INSERT INTO site_cursor (kind, last_id) VALUES ('ORDER', 0), ('FORM', 0);
