-- Раздел «Чаты» (chat-service): у всех ролей, как в боевой CRM.
-- Какие каналы видит менеджер, решает сам chat-service (состав каналов).
INSERT INTO role_sections (role_id, section)
SELECT r.id, 'CHATS' FROM roles r WHERE r.code IN ('ADMIN', 'HEAD', 'MANAGER');
