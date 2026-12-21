-- Базовая схема CRM. Деньги — numeric(18,2), время — timestamptz (UTC).

CREATE TABLE branches (
    id          BIGSERIAL PRIMARY KEY,
    code        VARCHAR(16)  NOT NULL UNIQUE,
    name        VARCHAR(128) NOT NULL,
    city        VARCHAR(128) NOT NULL,
    active      BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version     BIGINT       NOT NULL DEFAULT 0
);

CREATE TABLE roles (
    id            BIGSERIAL PRIMARY KEY,
    code          VARCHAR(32)  NOT NULL UNIQUE,
    name          VARCHAR(128) NOT NULL,
    all_branches  BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version       BIGINT       NOT NULL DEFAULT 0
);

CREATE TABLE role_sections (
    role_id  BIGINT      NOT NULL REFERENCES roles (id) ON DELETE CASCADE,
    section  VARCHAR(32) NOT NULL,
    PRIMARY KEY (role_id, section)
);

CREATE TABLE managers (
    id             BIGSERIAL PRIMARY KEY,
    login          VARCHAR(64)  NOT NULL UNIQUE,
    password_hash  VARCHAR(255) NOT NULL,
    full_name      VARCHAR(128) NOT NULL,
    phone          VARCHAR(16),
    branch_id      BIGINT REFERENCES branches (id),
    role_id        BIGINT       NOT NULL REFERENCES roles (id),
    active         BOOLEAN      NOT NULL DEFAULT TRUE,
    last_seen_at   TIMESTAMPTZ,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version        BIGINT       NOT NULL DEFAULT 0
);

CREATE TABLE clients (
    id          BIGSERIAL PRIMARY KEY,
    full_name   VARCHAR(255) NOT NULL,
    phone       VARCHAR(16)  NOT NULL UNIQUE,
    email       VARCHAR(128),
    city        VARCHAR(128),
    branch_id   BIGINT REFERENCES branches (id),
    note        TEXT,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version     BIGINT       NOT NULL DEFAULT 0
);
CREATE INDEX idx_clients_name ON clients (lower(full_name));

CREATE TABLE products (
    id          BIGSERIAL PRIMARY KEY,
    sku         VARCHAR(64)    NOT NULL UNIQUE,
    name        VARCHAR(512)   NOT NULL,
    price       NUMERIC(18, 2) NOT NULL CHECK (price >= 0),
    unit        VARCHAR(16)    NOT NULL DEFAULT 'шт',
    active      BOOLEAN        NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ    NOT NULL DEFAULT now(),
    version     BIGINT         NOT NULL DEFAULT 0
);

CREATE SEQUENCE order_number_seq START 1000;

CREATE TABLE orders (
    id                BIGSERIAL PRIMARY KEY,
    number            VARCHAR(32)    NOT NULL UNIQUE,
    external_id       VARCHAR(64) UNIQUE,
    source            VARCHAR(16)    NOT NULL,
    status            VARCHAR(24)    NOT NULL,
    client_id         BIGINT         NOT NULL REFERENCES clients (id),
    manager_id        BIGINT REFERENCES managers (id),
    branch_id         BIGINT REFERENCES branches (id),
    delivery_type     VARCHAR(16)    NOT NULL DEFAULT 'PICKUP',
    address           TEXT,
    customer_comment  TEXT,
    total             NUMERIC(18, 2) NOT NULL DEFAULT 0,
    paid              BOOLEAN        NOT NULL DEFAULT FALSE,
    deleted_at        TIMESTAMPTZ,
    created_at        TIMESTAMPTZ    NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ    NOT NULL DEFAULT now(),
    version           BIGINT         NOT NULL DEFAULT 0
);
CREATE INDEX idx_orders_status ON orders (status) WHERE deleted_at IS NULL;
CREATE INDEX idx_orders_manager ON orders (manager_id);
CREATE INDEX idx_orders_branch_created ON orders (branch_id, created_at DESC);
CREATE INDEX idx_orders_client ON orders (client_id);

CREATE TABLE order_items (
    id          BIGSERIAL PRIMARY KEY,
    order_id    BIGINT         NOT NULL REFERENCES orders (id) ON DELETE CASCADE,
    product_id  BIGINT REFERENCES products (id),
    name        VARCHAR(512)   NOT NULL,
    price       NUMERIC(18, 2) NOT NULL CHECK (price >= 0),
    quantity    NUMERIC(18, 3) NOT NULL CHECK (quantity > 0),
    position    INT            NOT NULL
);
CREATE INDEX idx_order_items_order ON order_items (order_id);

CREATE TABLE leads (
    id            BIGSERIAL PRIMARY KEY,
    external_id   VARCHAR(64) UNIQUE,
    source        VARCHAR(16)  NOT NULL,
    form_name     VARCHAR(255),
    name          VARCHAR(255),
    phone         VARCHAR(16)  NOT NULL,
    email         VARCHAR(128),
    product_name  VARCHAR(512),
    message       TEXT,
    status        VARCHAR(16)  NOT NULL,
    manager_id    BIGINT REFERENCES managers (id),
    branch_id     BIGINT REFERENCES branches (id),
    client_id     BIGINT REFERENCES clients (id),
    order_id      BIGINT REFERENCES orders (id),
    taken_at      TIMESTAMPTZ,
    deleted_at    TIMESTAMPTZ,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version       BIGINT       NOT NULL DEFAULT 0
);
-- Очередь заявок: самые старые новые заявки филиала
CREATE INDEX idx_leads_queue ON leads (branch_id, created_at) WHERE status = 'NEW' AND deleted_at IS NULL;
CREATE INDEX idx_leads_manager ON leads (manager_id);

CREATE TABLE comments (
    id           BIGSERIAL PRIMARY KEY,
    entity_type  VARCHAR(16) NOT NULL,
    entity_id    BIGINT      NOT NULL,
    author_id    BIGINT      NOT NULL REFERENCES managers (id),
    text         TEXT        NOT NULL,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_comments_entity ON comments (entity_type, entity_id, created_at);

CREATE TABLE history (
    id           BIGSERIAL PRIMARY KEY,
    entity_type  VARCHAR(16)  NOT NULL,
    entity_id    BIGINT       NOT NULL,
    actor_id     BIGINT REFERENCES managers (id),
    action       VARCHAR(64)  NOT NULL,
    details      VARCHAR(1024),
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_history_entity ON history (entity_type, entity_id, created_at);
