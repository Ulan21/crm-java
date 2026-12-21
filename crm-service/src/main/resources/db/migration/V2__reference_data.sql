-- Справочники: филиалы и роли. Пользователь-администратор создаётся при старте (см. AdminBootstrap).

INSERT INTO branches (code, name, city) VALUES
    ('ALA', 'Алматы', 'Алматы'),
    ('AST', 'Астана', 'Астана'),
    ('SHY', 'Шымкент', 'Шымкент'),
    ('KZO', 'Кызылорда', 'Кызылорда');

INSERT INTO roles (code, name, all_branches) VALUES
    ('ADMIN', 'Администратор', TRUE),
    ('HEAD', 'Руководитель отдела продаж', TRUE),
    ('MANAGER', 'Менеджер', FALSE);

INSERT INTO role_sections (role_id, section)
SELECT r.id, s.section
FROM roles r
CROSS JOIN (VALUES ('DASHBOARD'), ('ORDERS'), ('LEADS'), ('CLIENTS'), ('PRODUCTS'), ('MANAGERS'), ('TRASH')) AS s (section)
WHERE r.code = 'ADMIN';

INSERT INTO role_sections (role_id, section)
SELECT r.id, s.section
FROM roles r
CROSS JOIN (VALUES ('DASHBOARD'), ('ORDERS'), ('LEADS'), ('CLIENTS'), ('PRODUCTS'), ('TRASH')) AS s (section)
WHERE r.code = 'HEAD';

INSERT INTO role_sections (role_id, section)
SELECT r.id, s.section
FROM roles r
CROSS JOIN (VALUES ('DASHBOARD'), ('ORDERS'), ('LEADS'), ('CLIENTS'), ('PRODUCTS')) AS s (section)
WHERE r.code = 'MANAGER';
