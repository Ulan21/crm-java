-- Refresh-токены. Храним только SHA-256 хэш: утечка таблицы не даёт войти.
-- family_id объединяет цепочку ротаций одного входа: повторное использование старого токена = кража,
-- и тогда отзывается вся цепочка.
CREATE TABLE refresh_tokens (
    id           BIGSERIAL PRIMARY KEY,
    manager_id   BIGINT       NOT NULL REFERENCES managers (id) ON DELETE CASCADE,
    token_hash   VARCHAR(64)  NOT NULL UNIQUE,
    family_id    UUID         NOT NULL,
    expires_at   TIMESTAMPTZ  NOT NULL,
    revoked_at   TIMESTAMPTZ,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_refresh_tokens_manager ON refresh_tokens (manager_id) WHERE revoked_at IS NULL;
CREATE INDEX idx_refresh_tokens_family ON refresh_tokens (family_id);
