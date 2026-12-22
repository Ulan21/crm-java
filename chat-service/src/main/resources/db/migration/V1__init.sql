-- У чат-сервиса своя база (database per service). Модель повторяет боевую CRM:
-- чат = один клиент в одном канале (не «тикет»): закрытый чат переоткрывается новым сообщением клиента.

-- Канал — линия WhatsApp в ChatApp. Менеджеры канала стоят в очереди автораспределения.
CREATE TABLE channels (
    id           BIGINT PRIMARY KEY,           -- id канала, как в CRM (232, 492, 1229, 1307)
    name         VARCHAR(128) NOT NULL,
    branch_id    BIGINT,                        -- филиал CRM; null — канал общий
    auto_assign  BOOLEAN      NOT NULL DEFAULT TRUE,
    queue_ptr    BIGINT,                        -- последний получивший чат по кругу
    active       BOOLEAN      NOT NULL DEFAULT TRUE
);

CREATE TABLE channel_managers (
    channel_id    BIGINT       NOT NULL REFERENCES channels (id),
    manager_id    BIGINT       NOT NULL,        -- id сотрудника в CRM
    manager_name  VARCHAR(255) NOT NULL,
    in_queue      BOOLEAN      NOT NULL DEFAULT TRUE,   -- false: видит канал, но новые чаты не получает
    PRIMARY KEY (channel_id, manager_id)
);

CREATE TABLE chats (
    id                BIGSERIAL PRIMARY KEY,
    channel_id        BIGINT       NOT NULL REFERENCES channels (id),
    ext_chat_id       VARCHAR(128) NOT NULL,   -- id чата в ChatApp: 77011234567@c.us, группа — …@g.us
    is_group          BOOLEAN      NOT NULL DEFAULT FALSE,
    phone             VARCHAR(20),
    contact_name      VARCHAR(255),
    manager_id        BIGINT,
    manager_name      VARCHAR(255),
    unread            INT          NOT NULL DEFAULT 0,
    last_inbound_at   TIMESTAMPTZ,
    closed_at         TIMESTAMPTZ,
    close_msg_sent_at TIMESTAMPTZ,
    alerted_at        TIMESTAMPTZ,              -- когда завели уведомление «не ответили 10 минут»
    last_message_at   TIMESTAMPTZ,
    last_message      VARCHAR(200),
    last_direction    VARCHAR(8),
    created_at        TIMESTAMPTZ  NOT NULL,
    version           BIGINT       NOT NULL DEFAULT 0,
    UNIQUE (channel_id, ext_chat_id)
);
CREATE INDEX idx_chats_recent ON chats (last_message_at DESC);
CREATE INDEX idx_chats_manager ON chats (manager_id, last_message_at DESC);
-- кандидаты на уведомление: последнее сообщение от клиента, уведомления ещё нет
CREATE INDEX idx_chats_waiting ON chats (last_message_at) WHERE last_direction = 'IN' AND alerted_at IS NULL;

CREATE TABLE messages (
    id               BIGSERIAL PRIMARY KEY,
    chat_id          BIGINT       NOT NULL REFERENCES chats (id),
    direction        VARCHAR(8)   NOT NULL,   -- IN, OUT
    external_id      VARCHAR(128),            -- короткий id сообщения ChatApp (3EB0…)
    kind             VARCHAR(16)  NOT NULL,   -- text, image, video, audio, document
    text             TEXT         NOT NULL,
    media_url        VARCHAR(1024),
    file_name        VARCHAR(255),
    status           VARCHAR(16),             -- исходящие: PENDING → SENT → DELIVERED → READ | FAILED
    author_name      VARCHAR(255),            -- менеджер; «Телефон» — набрано на самом телефоне
    author_id        BIGINT,
    attempts         INT          NOT NULL DEFAULT 0,
    next_attempt_at  TIMESTAMPTZ,
    error            VARCHAR(512),
    created_at       TIMESTAMPTZ  NOT NULL
);
-- ChatApp присылает событие дважды, а о своих сообщениях — ещё и вебхуком: дубль отсекаем по id
CREATE UNIQUE INDEX uq_messages_external ON messages (external_id) WHERE external_id IS NOT NULL;
CREATE INDEX idx_messages_chat ON messages (chat_id, id DESC);
CREATE INDEX idx_messages_outbound_due ON messages (next_attempt_at) WHERE status = 'PENDING';

-- Токен API ChatApp: новых не больше 100 в сутки, поэтому храним между рестартами
CREATE TABLE provider_tokens (
    provider        VARCHAR(32)  PRIMARY KEY,
    access_token    VARCHAR(1024) NOT NULL,
    access_until    TIMESTAMPTZ  NOT NULL,
    refresh_token   VARCHAR(1024),
    refresh_until   TIMESTAMPTZ
);

CREATE TABLE settings (
    k  VARCHAR(64) PRIMARY KEY,
    v  TEXT        NOT NULL
);

-- Transactional outbox, как в CRM
CREATE TABLE outbox_events (
    id              BIGSERIAL PRIMARY KEY,
    event_id        UUID         NOT NULL UNIQUE,
    aggregate_type  VARCHAR(32)  NOT NULL,
    aggregate_id    BIGINT       NOT NULL,
    event_type      VARCHAR(64)  NOT NULL,
    payload         JSONB        NOT NULL,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    published_at    TIMESTAMPTZ,
    attempts        INT          NOT NULL DEFAULT 0,
    last_error      VARCHAR(1024)
);
CREATE INDEX idx_outbox_unpublished ON outbox_events (id) WHERE published_at IS NULL;
