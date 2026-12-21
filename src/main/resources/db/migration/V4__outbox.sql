-- Transactional outbox: событие пишется в ту же транзакцию, что и изменение заказа,
-- а отдельный процесс (OutboxRelay) доставляет его в Kafka. Так событие не теряется,
-- если Kafka недоступна, и не уходит, если транзакция откатилась.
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

-- Идемпотентность потребителей: Kafka гарантирует доставку «хотя бы один раз»,
-- поэтому повтор того же события должен распознаваться и пропускаться.
CREATE TABLE processed_events (
    consumer      VARCHAR(64)  NOT NULL,
    event_id      UUID         NOT NULL,
    processed_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (consumer, event_id)
);
