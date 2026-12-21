-- У сервиса уведомлений своя база (database per service): CRM в неё не ходит, он — в базу CRM.

-- Идемпотентность: Kafka доставляет «хотя бы один раз», повтор события распознаём по event_id.
CREATE TABLE processed_events (
    event_id      UUID         PRIMARY KEY,
    processed_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);

-- Журнал отправленных уведомлений.
CREATE TABLE notifications (
    id          BIGSERIAL PRIMARY KEY,
    event_id    UUID         NOT NULL REFERENCES processed_events (event_id),
    event_type  VARCHAR(64)  NOT NULL,
    channel     VARCHAR(16)  NOT NULL,
    text        TEXT         NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_notifications_created ON notifications (created_at DESC);
