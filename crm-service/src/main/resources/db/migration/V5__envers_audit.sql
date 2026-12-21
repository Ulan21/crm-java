-- Hibernate Envers: каждая транзакция, изменившая аудируемые сущности, — одна ревизия.
-- В *_aud лежит полный снимок строки на момент ревизии; revtype: 0 — создание, 1 — изменение, 2 — удаление.

CREATE TABLE revisions (
    id          BIGSERIAL PRIMARY KEY,
    timestamp   BIGINT NOT NULL,
    manager_id  BIGINT,
    request_id  VARCHAR(64)
);

CREATE TABLE orders_aud (
    id                BIGINT   NOT NULL,
    rev               BIGINT   NOT NULL REFERENCES revisions (id),
    revtype           SMALLINT,
    created_at        TIMESTAMPTZ,
    updated_at        TIMESTAMPTZ,
    number            VARCHAR(32),
    external_id       VARCHAR(64),
    source            VARCHAR(16),
    status            VARCHAR(24),
    client_id         BIGINT,
    manager_id        BIGINT,
    branch_id         BIGINT,
    delivery_type     VARCHAR(16),
    address           TEXT,
    customer_comment  TEXT,
    total             NUMERIC(18, 2),
    paid              BOOLEAN,
    deleted_at        TIMESTAMPTZ,
    PRIMARY KEY (id, rev)
);

CREATE TABLE order_items_aud (
    id          BIGINT NOT NULL,
    rev         BIGINT NOT NULL REFERENCES revisions (id),
    revtype     SMALLINT,
    order_id    BIGINT,
    product_id  BIGINT,
    name        VARCHAR(512),
    price       NUMERIC(18, 2),
    quantity    NUMERIC(18, 3),
    position    INT,
    PRIMARY KEY (id, rev)
);
CREATE INDEX idx_order_items_aud_order ON order_items_aud (order_id, rev);

CREATE TABLE clients_aud (
    id          BIGINT NOT NULL,
    rev         BIGINT NOT NULL REFERENCES revisions (id),
    revtype     SMALLINT,
    created_at  TIMESTAMPTZ,
    updated_at  TIMESTAMPTZ,
    full_name   VARCHAR(255),
    phone       VARCHAR(16),
    email       VARCHAR(128),
    city        VARCHAR(128),
    branch_id   BIGINT,
    note        TEXT,
    PRIMARY KEY (id, rev)
);

CREATE TABLE products_aud (
    id          BIGINT NOT NULL,
    rev         BIGINT NOT NULL REFERENCES revisions (id),
    revtype     SMALLINT,
    created_at  TIMESTAMPTZ,
    updated_at  TIMESTAMPTZ,
    sku         VARCHAR(64),
    name        VARCHAR(512),
    price       NUMERIC(18, 2),
    unit        VARCHAR(16),
    active      BOOLEAN,
    PRIMARY KEY (id, rev)
);

CREATE TABLE leads_aud (
    id            BIGINT NOT NULL,
    rev           BIGINT NOT NULL REFERENCES revisions (id),
    revtype       SMALLINT,
    created_at    TIMESTAMPTZ,
    updated_at    TIMESTAMPTZ,
    external_id   VARCHAR(64),
    source        VARCHAR(16),
    form_name     VARCHAR(255),
    name          VARCHAR(255),
    phone         VARCHAR(16),
    email         VARCHAR(128),
    product_name  VARCHAR(512),
    message       TEXT,
    status        VARCHAR(16),
    manager_id    BIGINT,
    branch_id     BIGINT,
    client_id     BIGINT,
    order_id      BIGINT,
    taken_at      TIMESTAMPTZ,
    deleted_at    TIMESTAMPTZ,
    PRIMARY KEY (id, rev)
);
