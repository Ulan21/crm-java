# CRM для отдела продаж — микросервисы на Java / Spring Boot

Бэкенд CRM для компании с несколькими филиалами: заказы, заявки с сайта, база клиентов, каталог,
сотрудники с ролями, сводка продаж. Модель данных и бизнес-правила взяты из реальной CRM,
которая работает в продакшене у торговой компании (там она на Python/FastAPI). Здесь та же предметная
область переписана на Java так, как это принято в коммерческой разработке: несколько сервисов,
Kafka между ними, API Gateway, кэш и блокировки в Redis.

![CI](https://github.com/Ulan21/crm-java/actions/workflows/ci.yml/badge.svg)

![Java](https://img.shields.io/badge/Java-25-orange) ![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2-green)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-18-blue) ![Kafka](https://img.shields.io/badge/Kafka-4.4-black)
![Redis](https://img.shields.io/badge/Redis-8-red)

## Архитектура

```
                       ┌─────────────────────────────┐
  браузер / сайт ────► │ gateway  :8080              │  маршруты, лимиты запросов (Redis),
                       │ Spring Cloud Gateway        │  X-Request-Id, CORS
                       └──────┬───────────────┬──────┘
                 /api/**      │               │  /api/notifications/**
                              ▼               ▼
          ┌───────────────────────┐     ┌──────────────────────────┐
          │ crm-service           │     │ notification-service     │
          │ заказы, заявки,       │     │ уведомления в Telegram,  │
          │ клиенты, менеджеры    │◄────│ журнал отправок          │
          │                       │ REST│ (circuit breaker)        │
          │ PostgreSQL: crm       │ /internal                      │
          │  └ outbox_events ─────┼──┐  │ PostgreSQL: notifications│
          └──────────┬────────────┘  │  └────────────▲─────────────┘
                     │ Redis         │ Kafka         │
                     ▼               └► crm.order-events, crm.lead-events
               кэш, лимиты,                      (+ *-dlt)
               ShedLock
```

| Модуль | Что делает |
|---|---|
| `gateway` | Единая точка входа. Маршрутизирует запросы, ограничивает частоту запросов по IP (на вход — строже), проставляет `X-Request-Id`. Внутренний API `/internal/**` наружу не публикует |
| `crm-service` | Основной сервис: заказы, заявки, клиенты, каталог, менеджеры, сводка. Публикует события через transactional outbox. История версий через Hibernate Envers |
| `notification-service` | Отдельный сервис со своей базой. Читает события из Kafka, отправляет в Telegram, ведёт журнал. Имя менеджера получает из CRM по REST под защитой circuit breaker |
| `frontend` | Vue 3 + TypeScript + Vite + Pinia: сводка, заказы с историей версий, очередь заявок, клиенты, каталог, сотрудники, журнал уведомлений. Автопродление токена одним запросом на все параллельные вызовы |
| `crm-events` | Общая библиотека: контракты событий (формат JSON), имена топиков. Тест фиксирует формат, чтобы он не поменялся незаметно |

## Стек

| Что | Чем |
|---|---|
| Язык, сборка | Java 25, Maven (wrapper) |
| Фреймворк | Spring Boot 4.2: Web MVC, Data JPA (Hibernate 7), Validation, Security 7, Actuator |
| Микросервисы | Spring Cloud 2026: Gateway (WebFlux) с Redis Rate Limiter, HTTP Interface-клиенты, Resilience4j (circuit breaker, retry) |
| Аудит | Hibernate Envers: снимок заказа на каждой версии, автор и `X-Request-Id` правки |
| БД и миграции | PostgreSQL 18, Flyway |
| Авторизация | JWT (HS256) через OAuth2 Resource Server + refresh-токены с ротацией, BCrypt, роли и разделы, `@PreAuthorize` |
| Брокер сообщений | Apache Kafka 4 (KRaft), Spring Kafka: transactional outbox, идемпотентный потребитель, DLT |
| Кэш и координация | Redis 8: Spring Cache, ShedLock (распределённые блокировки задач), счётчики попыток входа (Lua) |
| Устойчивость | `@Retryable` из Spring 7 (повторы с растущей паузой), таймауты HTTP-клиента |
| Маппинг | MapStruct |
| Документация API | springdoc-openapi (Swagger UI) |
| Тесты | JUnit 6, AssertJ, Mockito, MockMvc, Testcontainers (PostgreSQL, Redis, Kafka), WireMock, Awaitility, ArchUnit, JaCoCo |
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
- **События и уведомления** — создание, отмена и назначение заказа, новая заявка уходят в Kafka;
  сервис уведомлений читает их и пишет в Telegram.

## Как ходят события

```
  crm-service                                    Kafka                  notification-service
┌──────────────────────────────┐         ┌───────────────────┐       ┌──────────────────────────┐
│ OrderService                 │         │ crm.order-events  │       │ EventListener            │
│  ├ UPDATE orders             │  relay  │ crm.lead-events   │       │  ├ INSERT processed_events│
│  └ INSERT outbox_events      │ ──────► │  (ключ = id,      │ ────► │  │  ON CONFLICT → дубль, │
│     (одна транзакция)        │  1 сек  │   3 партиции)     │       │  │  пропускаем           │
└──────────────────────────────┘         └────────┬──────────┘       │  └ Telegram (@Retryable)  │
           OutboxRelay: SKIP LOCKED + ShedLock    │ 3 неудачи        └──────────────────────────┘
                                                  ▼
                                          *-dlt (dead letter)
```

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
6. **Короткий access + refresh с ротацией.** Access-токен (JWT) живёт 15 минут, refresh — 30 дней.
   В базе хранится только SHA-256 хэш refresh-токена. Каждый refresh выдаёт новый токен и отзывает старый.
   Если кто-то предъявит уже отозванный токен, значит его украли: отзывается вся цепочка этого входа
   (тест `RefreshTokenIT`). Смена или сброс пароля и отключение учётки закрывают все сессии.
   Плюс валидатор JWT при каждом запросе проверяет, что учётка активна.
7. **Защита от перебора пароля.** После 5 неудачных попыток логин блокируется на 15 минут (`429` + `Retry-After`).
   Счётчик ведётся по логину, а не по IP, потому что менеджеры филиала выходят в интернет через один NAT.
   Время ответа не выдаёт, существует ли логин.
8. **Transactional outbox вместо «отправить в Kafka из сервиса».** Если слать в Kafka прямо в транзакции,
   то при откате заказа событие уже ушло, а при недоступной Kafka падает создание заказа. Поэтому событие
   пишется в таблицу `outbox_events` той же транзакцией, а `OutboxRelay` раз в секунду отправляет пачку в Kafka
   (`acks=all`, идемпотентный продюсер) и отмечает отправленные. Отправка строго по порядку: при ошибке пачка
   останавливается, чтобы «Заказ отменён» не обогнал «Заказ создан». Бизнес-модули Kafka не видят — это
   проверяет ArchUnit.
9. **Потребитель идемпотентен.** Гарантия доставки — «хотя бы один раз», дубли возможны. Отметка в
   `processed_events` (`INSERT … ON CONFLICT DO NOTHING`) и отправка уведомления — в одной транзакции:
   упала отправка — откатилась отметка — Kafka доставит снова. Тест шлёт одно событие дважды и проверяет,
   что уведомление одно.
10. **Dead letter topic.** После нескольких повторов с растущей паузой сообщение уходит в `*-dlt` с причиной
    в заголовках и не блокирует партицию. Битый JSON уходит туда сразу, без повторов. DLT-топики создаются
    заранее: без этого первая отправка в DLT ждала автосоздания топика и подвешивала потребителя (поймано тестом).
11. **Redis для того, что должно быть общим у нескольких экземпляров.** Счётчик попыток входа (в памяти процесса
    перебор обходился бы попаданием на соседний экземпляр). Блокировки фоновых задач через ShedLock: relay и
    чистка не запускаются дважды. Кэш сводки с ключом по видимости пользователя: менеджер Алматы не получит
    закэшированную сводку по всем филиалам. Если Redis недоступен, вход продолжает работать (fail-open).
12. **Версионированный ключ кэша вместо `@CacheEvict`.** Тест поймал гонку: читатель начинал чтение до коммита
    изменения, а клал результат в кэш уже после сброса, и устаревший список жил час. `transactionAware()` не
    помог: читатель с длинной транзакцией откладывал запись ещё дальше. Теперь в ключе есть номер версии,
    который растёт после коммита. Старые данные остаются под старой версией и никем не читаются.
13. **База на каждый сервис.** У notification-service своя PostgreSQL-база; в таблицы CRM он не ходит.
    Данные, которые ему нужны (номер заказа, филиал), едут прямо в событии (event-carried state transfer).
    Контракт событий — отдельный модуль `crm-events`, статусы в нём строками: новый статус в CRM не роняет
    потребителя, а незнакомые поля и типы событий он пропускает.
14. **Синхронный вызов — только с защитой.** За именем менеджера notification-service ходит в CRM
    (`/internal/managers/{id}`, свой токен, наружу через gateway не опубликован). Короткие таймауты, retry
    и circuit breaker: если CRM лежит, после серии ошибок сервис на 30 секунд перестаёт туда ходить,
    а уведомление уходит с «менеджер #5» вместо имени. Тест `crmOutageOpensCircuitBreaker` проверяет и
    размыкание, и то, что лишних вызовов не было.
15. **Gateway как первая линия защиты.** Лимит на `/api/auth/login` — 10 запросов в запас и 1 в секунду
    с одного IP: перебор паролей упирается в `429` ещё до CRM (вторая линия — блокировка логина в CRM).
    Счётчики лимитов в Redis, поэтому они общие для всех экземпляров gateway.
16. **Hibernate Envers рядом с ручным журналом.** Журнал (`history`) отвечает на «что сделали», Envers — «каким
    был заказ целиком в тот момент». `GET /api/orders/{id}/revisions` отдаёт снимок заказа и его позиций на каждой
    версии, автора (из JWT) и `X-Request-Id` от gateway: по нему правку можно найти в логах всех сервисов.
17. **История пишется в той же транзакции,** что и изменение (`Propagation.MANDATORY`): журнал не может
   разойтись с данными.
18. **Ошибки в формате RFC 9457** (`application/problem+json`) с машинным `code`: `bad_transition`, `not_paid`,
   `stale_data`, `validation_failed` (с полями) и т.д.
19. **Без N+1.** Списки грузятся одним запросом через `@EntityGraph`, `open-in-view` выключен.
20. **Деньги — `BigDecimal` и `numeric(18,2)`, время — `Instant` и `timestamptz` в UTC.**
    Цена копируется в позицию заказа: смена прайса не меняет старые заказы.
21. **Схема БД — только через Flyway,** Hibernate её лишь проверяет (`ddl-auto: validate`).

## Структура

```
crm-events/            контракты событий (общая библиотека)
gateway/               Spring Cloud Gateway
notification-service/  inbox/ (потребитель), delivery/ (Telegram), crm/ (клиент + circuit breaker), history/
crm-service/           основной сервис, код разложен по фичам:
```

```
crm-service/src/main/java/kz/signtech/crm/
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
├── outbox/       transactional outbox → Kafka
├── audit/        Hibernate Envers: ревизии и история версий заказа
├── internal/     внутренний API для других сервисов
└── common/       ошибки, базовая сущность, пагинация, телефоны, конфиги
crm-service/src/main/resources/db/migration/   миграции Flyway
```

## Запуск

**Через Docker** (нужен только Docker):

```bash
docker compose up --build
```

Поднимутся PostgreSQL (две базы), Redis, Kafka, Kafka UI и три сервиса. Наружу открыт только gateway.
Swagger UI: http://localhost:8080/api/docs, вход: `admin` / `admin12345`.
Kafka UI (топики, сообщения, отставание потребителей): http://localhost:8090.
Чтобы уведомления шли в Telegram, задайте `TELEGRAM_BOT_TOKEN` и `TELEGRAM_CHAT_ID` в `.env`.

**Без Docker** (нужны JDK 25, PostgreSQL с базами `crm` и `notifications`, Redis и Kafka):

```bash
./mvnw -DskipTests install
PORT=8081 ADMIN_PASSWORD=admin12345 java -jar crm-service/target/crm-service-*.jar
PORT=8082 CRM_URL=http://localhost:8081 java -jar notification-service/target/notification-service-*.jar
PORT=8080 CRM_URL=http://localhost:8081 NOTIFICATION_URL=http://localhost:8082 java -jar gateway/target/gateway-*.jar
```

**Фронтенд** (нужен Node.js 24, бэкенд уже запущен):

```bash
cd frontend && npm install && npm run dev      # http://localhost:5173, запросы /api идут в gateway
BASE=http://localhost:8080 npm run seed         # демо-данные: товары, сотрудники, заказы, заявки
```

Входы после `seed`: `admin` / `admin12345`, `head` / `password1` (руководитель, все филиалы),
`aidana` / `password1` (менеджер Алматы — видит только свой филиал).

Если `ADMIN_PASSWORD` не задан, при первом запуске пароль администратора сгенерируется и один раз напечатается в лог.

## Тесты

```bash
./mvnw verify          # все модули: юнит + интеграционные (Testcontainers, WireMock), отчёты: */target/site/jacoco
./mvnw test            # только юнит-тесты, без БД
```

- `*Test` — юнит-тесты (Surefire): автомат статусов, правила заказа и заявки, нормализация телефонов,
  правила назначения на моках Mockito.
- `*IT` — интеграционные (Failsafe): реальный HTTP-запрос через MockMvc → Spring Security → сервис → PostgreSQL,
  плюс полный путь события: outbox → Kafka → потребитель → уведомление, дубли, DLT, кэш в Redis.
- `NotificationIT` — сервис уведомлений с настоящими Kafka и PostgreSQL; Telegram и CRM — поддельные HTTP-серверы
  (WireMock): повторы при сбое Telegram, дубли, DLT, circuit breaker при падении CRM, доступ к журналу по JWT.
- `GatewayIT` — маршруты, закрытый `/internal`, `X-Request-Id`, лимит на вход по IP.
- `ContractTest` — формат JSON событий в `crm-events`.
- `ArchitectureTest` — правила архитектуры на ArchUnit: контроллеры не ходят в репозитории и не отдают сущности,
  бизнес-модули не зависят от Kafka, модуль клиентов не зависит от заказов, нет внедрения через поля.

Без Docker интеграционные тесты можно направить на уже запущенные сервисы:
`TEST_DB_URL=… TEST_NOTIFICATIONS_DB_URL=… TEST_REDIS_HOST=localhost TEST_KAFKA_BOOTSTRAP=localhost:9092`.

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

- [x] Refresh-токены с ротацией и ограничение попыток входа
- [ ] Чаты WhatsApp/Instagram (вебхуки, очередь диалогов)
- [ ] Обмен с 1С: остатки и продажи через OData
- [x] Уведомления в Telegram через Kafka
- [x] Микросервисы: gateway, notification-service, контракты событий
- [x] История версий (Hibernate Envers)
- [ ] Трассировка запросов (OpenTelemetry) и дашборды Grafana
- [x] Фронтенд (Vue 3 + TypeScript)
