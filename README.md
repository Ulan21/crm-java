# CRM для отдела продаж — Java / Spring Boot

Бэкенд CRM для компании с несколькими филиалами: заказы, заявки с сайта, база клиентов, каталог,
сотрудники с ролями, сводка продаж. Модель данных и бизнес-правила взяты из реальной CRM,
которая работает в продакшене у торговой компании (там она на Python/FastAPI). Здесь та же предметная
область переписана на Java так, как это принято в коммерческой разработке.

![Java](https://img.shields.io/badge/Java-25-orange) ![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2-green)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-18-blue)

## Стек

| Что | Чем |
|---|---|
| Язык, сборка | Java 25, Maven (wrapper) |
| Фреймворк | Spring Boot 4.2: Web MVC, Data JPA (Hibernate 7), Validation, Security 7, Actuator |
| БД и миграции | PostgreSQL 18, Flyway |
| Авторизация | JWT (HS256) через OAuth2 Resource Server, BCrypt, роли и разделы, `@PreAuthorize` |
| Маппинг | MapStruct |
| Документация API | springdoc-openapi (Swagger UI) |
| Тесты | JUnit 6, AssertJ, Mockito, MockMvc, Testcontainers, JaCoCo |
| Эксплуатация | Docker (многоступенчатая сборка, слои), docker compose, GitHub Actions, Prometheus-метрики, структурные логи (ECS) в проде |

## Что умеет

- **Заказы** — статусы как конечный автомат (`NEW → PROCESSING → AWAITING_PAYMENT → ASSEMBLING → SHIPPING → DONE`,
  отмена из любого незавершённого). Нельзя завершить неоплаченный заказ, нельзя менять состав после начала сборки.
  Фильтры, поиск по номеру и телефону в любом формате, назначение ответственного, корзина с восстановлением.
- **Заявки** — очередь по филиалам: менеджер жмёт «Взять следующую» и получает самую старую заявку.
  Заявка превращается в заказ, клиент при этом находится по телефону или создаётся.
- **Клиенты** — один телефон = один клиент (номера `8 701…`, `+7 (701)…`, `701…` приводятся к одному виду).
  В карточке клиента есть сводка: число заказов, сумма, дата последнего заказа.
- **Филиалы и доступ** — менеджер видит только свой филиал. Руководитель и админ видят все.
  Доступ к разделам задаётся ролью.
- **Лента** — комментарии и журнал действий (кто, когда, что изменил) у заказов, заявок и клиентов.
- **Сводка** — выручка, средний чек, заказы по статусам, топ менеджеров за период. Период считается по времени Алматы.
- **Вебхуки сайта** — приём заказов и заявок с сайта и из мобильного приложения по общему секрету.

## Инженерные решения

Здесь собраны решения, о которых обычно спрашивают на собеседовании.

1. **Бизнес-правила живут в сущностях.** У `Order` нет `setStatus()`, есть `changeStatus()`, и он проверяет переход.
   Разрешённые переходы описаны в одном месте — `OrderStatus.allowedNext()`.
2. **Два менеджера не возьмут одну заявку.** Выборка из очереди сделана как `SELECT … FOR UPDATE SKIP LOCKED`:
   второй менеджер не ждёт блокировку, а сразу получает следующую заявку.
   Тест `LeadQueueIT` проверяет это на 10 параллельных потоках.
3. **Оптимистичная блокировка.** У каждой сущности есть `@Version`. Клиент может передать `expectedVersion`,
   и если запись успел изменить кто-то другой, придёт `409 stale_data`, а не тихая перезапись.
4. **Идемпотентные вебхуки.** Сайт после таймаута шлёт заказ повторно. Повтор с тем же `externalId` вернёт
   `200` и тот же id. Гонку одновременных дублей ловит `UNIQUE(external_id)`, это тоже проверено тестом.
5. **Чужой филиал отвечает 404, а не 403.** Так нельзя узнать, существует ли заказ с таким номером.
6. **Отключённый сотрудник теряет доступ сразу.** Токен живёт 12 часов, но при каждом запросе валидатор JWT
   проверяет, что учётка активна.
7. **Уведомления — после коммита.** Доменные события (`OrderCreated`, `OrderStatusChanged`) обрабатываются через
   `@TransactionalEventListener` + `@Async`. Если транзакция откатилась, уведомление не уйдёт, а медленный
   внешний сервис не тормозит ответ API.
8. **История пишется в той же транзакции,** что и изменение (`Propagation.MANDATORY`): журнал не может
   разойтись с данными.
9. **Ошибки в формате RFC 9457** (`application/problem+json`) с машинным `code`: `bad_transition`, `not_paid`,
   `stale_data`, `validation_failed` (с полями) и т.д.
10. **Без N+1.** Списки грузятся одним запросом через `@EntityGraph`, `open-in-view` выключен.
11. **Деньги — `BigDecimal` и `numeric(18,2)`, время — `Instant` и `timestamptz` в UTC.**
    Цена копируется в позицию заказа: смена прайса не меняет старые заказы.
12. **Схема БД — только через Flyway,** Hibernate её лишь проверяет (`ddl-auto: validate`).

## Структура

Код разложен по фичам: каждая папка — отдельный модуль предметной области.

```
src/main/java/kz/signtech/crm/
├── auth/         вход, профиль, смена пароля
├── security/     JWT, роли/разделы, CurrentUser, вебхук-секрет, первый админ
├── branch/       филиалы
├── manager/      сотрудники и роли
├── client/       база клиентов
├── product/      каталог
├── order/        заказы: сущность, статусы, фильтры, события
├── lead/         заявки и очередь
├── timeline/     комментарии и история
├── dashboard/    сводка продаж
├── integration/  вебхуки сайта
├── trash/        корзина
└── common/       ошибки, базовая сущность, пагинация, телефоны, конфиги
src/main/resources/db/migration/   миграции Flyway
```

## Запуск

**Через Docker** (нужен только Docker):

```bash
docker compose up --build
```

Swagger UI: http://localhost:8080/api/docs, вход: `admin` / `admin12345`.

**Без Docker** (нужны JDK 25 и PostgreSQL):

```bash
export DB_URL=jdbc:postgresql://localhost:5432/crm DB_USER=crm DB_PASSWORD=crm ADMIN_PASSWORD=admin12345
./mvnw spring-boot:run
```

Если `ADMIN_PASSWORD` не задан, при первом запуске пароль администратора сгенерируется и один раз напечатается в лог.

## Тесты

```bash
./mvnw verify          # юнит + интеграционные (PostgreSQL в Testcontainers), отчёт: target/site/jacoco
./mvnw test            # только юнит-тесты, без БД
```

- `*Test` — юнит-тесты (Surefire): автомат статусов, правила заказа и заявки, нормализация телефонов,
  правила назначения на моках Mockito.
- `*IT` — интеграционные (Failsafe): реальный HTTP-запрос через MockMvc → Spring Security → сервис → PostgreSQL.

Без Docker интеграционные тесты можно направить на готовую базу: `TEST_DB_URL=jdbc:postgresql://localhost:5432/crm_test`.

## Пример: от заявки до заказа

```bash
# заявка с сайта
curl -X POST localhost:8080/api/integration/site/leads -H "X-Webhook-Secret: dev-webhook-secret" \
  -H "Content-Type: application/json" \
  -d '{"externalId":"form-1","name":"Saule","phone":"87012223344","branchCode":"ALA"}'

TOKEN=$(curl -s -X POST localhost:8080/api/auth/login -H "Content-Type: application/json" \
  -d '{"login":"admin","password":"admin12345"}' | jq -r .accessToken)

# взять следующую из очереди и оформить заказ
curl -X POST localhost:8080/api/leads/queue/next -H "Authorization: Bearer $TOKEN"
curl -X POST localhost:8080/api/leads/1/convert -H "Authorization: Bearer $TOKEN" \
  -H "Content-Type: application/json" -d '{"items":[{"name":"Montazh","price":50000,"quantity":1}]}'
```

## Дальше

Чего нет из боевой версии CRM — это следующие шаги:

- [ ] Refresh-токены и ограничение попыток входа
- [ ] Чаты WhatsApp/Instagram (вебхуки, очередь диалогов)
- [ ] Обмен с 1С: остатки и продажи через OData
- [ ] Уведомления в Telegram (точка подключения: `OrderNotifications`)
- [ ] Фронтенд (Vue 3)
