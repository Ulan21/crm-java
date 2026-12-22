# CRM для отдела продаж — микросервисы на Java / Spring Boot

CRM торговой компании с несколькими филиалами: заказы с сайта, заявки, чаты WhatsApp, клиенты, каталог из 1С,
роли сотрудников, сводка продаж. Бизнес-правила и интеграции — по рабочей CRM компании.

**6 сервисов · Kafka · интеграции с 1С, ChatApp (WhatsApp) и сайтом на Битриксе · 150+ тестов · CI · живое демо**

![CI](https://github.com/Ulan21/crm-java/actions/workflows/ci.yml/badge.svg)
![Java](https://img.shields.io/badge/Java-25-orange) ![Spring Boot](https://img.shields.io/badge/Spring%20Boot-4.2-green)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-18-blue) ![Kafka](https://img.shields.io/badge/Kafka-4.4-black)
![Redis](https://img.shields.io/badge/Redis-8-red) ![Vue](https://img.shields.io/badge/Vue-3-42b883)

## Демо

**https://ulan-crm-91-147-91-217.sslip.io** — вход `demo` / `demo2026` · мониторинг: [/grafana](https://ulan-crm-91-147-91-217.sslip.io/grafana)

Каталог в демо — живой из 1С (2 600 позиций с ценами и остатками), чаты — реальная переписка в обезличенном виде,
заказы и заявки повторяют реальную статистику; персональных данных клиентов нет.

| Чаты WhatsApp | Каталог из 1С |
|---|---|
| ![Чаты](docs/screenshots/chats.jpg) | ![Каталог из 1С](docs/screenshots/catalog-1c.jpg) |
| **Заказы** | **Сводка продаж** |
| ![Заказы](docs/screenshots/orders.jpg) | ![Сводка](docs/screenshots/dashboard.jpg) |

## Возможности

- **Заказы** — статусы как конечный автомат, оплата, назначение менеджера, история версий заказа, корзина.
- **Заявки** — очередь по филиалам: «Взять следующую» отдаёт самую старую заявку, два менеджера не получат одну.
- **Чаты WhatsApp** — раздача новых клиентов по кругу, переоткрытие закрытых чатов, статусы доставки,
  сообщение при закрытии, уведомление «клиенту не ответили 10 минут».
- **Обмен с 1С** — номенклатура, розничные цены и складские остатки по OData; исключения из каталога.
- **Заказы с сайта** — из базы Битрикса по вебхуку и сверкой, включая заказы мобильного приложения.
- **Доступ** — роли и разделы, менеджер видит только свой филиал; JWT + refresh-токены с ротацией.
- **Уведомления** — события через Kafka в Telegram, журнал отправок.
- **Сводка и мониторинг** — выручка, средний чек, топ менеджеров; Prometheus + Grafana с бизнес-метриками.

## Архитектура

```
 браузер / сайт ──► gateway ──┬─► crm-service ─────────────┐   заказы, заявки, клиенты, каталог, роли
 (Vue 3 + TS)    лимиты, CORS │   PostgreSQL + outbox      │
                 X-Request-Id ├─► chat-service ──► ChatApp │   чаты WhatsApp
                              ├─► integration-service ──►  │   1С (OData), сайт (Битрикс, MySQL)
                              └─► notification-service ◄───┴── Kafka ──► Telegram
                                  Redis: кэш, лимиты, распределённые блокировки
```

| Сервис | Ответственность |
|---|---|
| `gateway` | Spring Cloud Gateway: маршруты, лимиты запросов по IP в Redis, `X-Request-Id`, CORS; `/internal` наружу закрыт |
| `crm-service` | Основной домен; события через transactional outbox; аудит через Hibernate Envers |
| `chat-service` | Вебхуки ChatApp, правила сессий и раздачи, очередь исходящих с повторами |
| `integration-service` | Обмен с 1С и сайтом, журнал запусков |
| `notification-service` | Потребитель Kafka, Telegram, circuit breaker на вызовы CRM |
| `crm-events` | Контракты событий, зафиксированные тестом |

У каждого сервиса своя база PostgreSQL и миграции Flyway.

## Стек

Java 25 · Spring Boot 4.2 (Web MVC, Data JPA / Hibernate 7, Security 7, Validation, Actuator) · Spring Cloud Gateway ·
Spring Kafka · Resilience4j · Hibernate Envers · MapStruct · PostgreSQL 18 · Flyway · Kafka 4 (KRaft) · Redis 8 ·
ShedLock · springdoc-openapi · Micrometer / Prometheus / Grafana · Docker, docker compose · GitHub Actions ·
Vue 3, TypeScript, Vite, Pinia.

Тесты: JUnit, Mockito, MockMvc, Testcontainers (PostgreSQL, Kafka, Redis), WireMock, Awaitility, ArchUnit, JaCoCo.

## Ключевые решения

- **Transactional outbox.** Событие пишется в одной транзакции с заказом и уходит в Kafka фоновым relay
  строго по порядку; потребители идемпотентны (`processed_events`), ошибки — в DLT.
- **Конкурентность без гонок.** Очереди заявок, чатов и исходящих сообщений — `SELECT … FOR UPDATE SKIP LOCKED`;
  раздача чатов по кругу — под блокировкой строки канала; `@Version` и `409` при параллельной правке.
- **Безопасность.** Access-токен 15 минут, refresh с ротацией и обнаружением повторного использования,
  блокировка перебора пароля, чужой филиал отвечает `404`, вебхуки — по секрету с проверкой за постоянное время.
- **Устойчивость интеграций.** Таймауты, retry и circuit breaker на синхронных вызовах; вебхук ChatApp отвечает
  без походов наружу; токен ChatApp хранится в базе (лимит 100 выдач в сутки).
- **Обмен с 1С снимком.** Каталог и остатки приходят целиком: повтор безопасен, пропавшее снимается с продажи.
  Учтены особенности OData 1С: обязательная сортировка страниц, бухрегистр без фильтра по счёту.
- **База сайта только на чтение**, сверка по курсору продолжает с места после сбоя.
- **Чистая модель.** Правила — в сущностях (`order.changeStatus()` вместо сеттеров), ошибки — RFC 9457 с машинным
  `code`, без N+1, деньги в `BigDecimal`, время в UTC; архитектурные правила проверяет ArchUnit.
- **Наблюдаемость.** Метрики на отдельном порту, бизнес-метрики считаются после коммита, два дашборда Grafana
  поднимаются из репозитория.

## Запуск

```bash
docker compose up --build
```

Фронтенд — http://localhost:3000, Swagger — http://localhost:8080/api/docs (`admin` / `admin12345`),
Grafana — http://localhost:3001, Kafka UI — http://localhost:8090.
Доступы к внешним системам (ChatApp, 1С, база сайта, Telegram) задаются в `.env`; без них сервисы работают
в автономном режиме: ответы в чатах пишутся в лог, обмен с 1С и сайтом выключен.

## Тесты

```bash
./mvnw verify
```

Юнит- и интеграционные тесты на настоящих PostgreSQL, Kafka и Redis (Testcontainers); внешние системы —
WireMock с ответами в формате живых API (1С OData, ChatApp, Telegram), база сайта — таблицы Битрикса в H2.
Проверяются сквозные сценарии: заказ → outbox → Kafka → уведомление, дубли и DLT, параллельная выдача заявок,
раздача и переоткрытие чатов, обмен с 1С и сайтом, circuit breaker при падении CRM, права доступа.
