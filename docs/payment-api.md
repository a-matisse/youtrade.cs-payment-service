# API платёжного сервиса

Подключайтесь к внутреннему адресу `http://<payment-service-host>:17555`. Определение методов и создание счетов не требуют заголовка `Authorization`. Финансовая сверка требует проектный Bearer-токен. Во всех запросах необходим query-параметр `project`. Поддерживаются `lis-tm` и `twister-pay`.

## Доступные способы оплаты

```http
GET /payment/methods?project=twister-pay
```

HTTP `200` возвращает массив доступных способов, например `["HELEKET","TRYBIT"]`. Если для проекта ни один провайдер не настроен, вернётся `[]`.

## Создание платежа

```http
POST /payment/create/trybit?project=twister-pay&id=order-42&amount=100.25
POST /payment/create/heleket?project=twister-pay&id=order-42&amount=100.25
```

Все параметры передаются в query, тело запроса пустое. `id` — ID заказа в вызывающем сервисе. `amount` — положительная десятичная сумма в USD. При HTTP `200` отправьте пользователя по ссылке `url`.

```json
{"id":"order-42","amount":100.25,"type":"TRYBIT","url":"https://pay.trybit.com/INVOICE_ID"}
```

| HTTP | Причина |
| --- | --- |
| `400` | Ошибка параметров, включая отсутствующий или неизвестный `project`, либо отказ Heleket при создании |
| `502` | Ошибка запроса или ответа TryBit |
| `503` | Провайдер не настроен для выбранного проекта |

## Результат оплаты

Читайте Redis Stream `youtrade-payment`. Поле записи `payload` содержит JSON.

```json
{"project":"twister-pay","id":"order-42","amount":100.25,"type":"TRYBIT","status":"COMPLETED","paidAt":"2026-11-28T14:15:16.123456Z"}
```

- `status` принимает значения `PENDING`, `COMPLETED` и `CANCELLED`.
- Для Heleket и TryBit `amount` содержит выставленную сумму инвойса в USD. При подтверждённой оплате фактически уплаченная клиентом USD-сумма приходит отдельным числом `receivedAmountUsd`.
- Отдельный вариант `type: TELEGRAM` публикуется другим сервисом. В нём `amount` — число Stars, а не USD, и финансовых полей провайдера нет. События без `project` относятся к `lis-tm` по [прежнему контракту](patch-20261125/api-update-20261125/payment-projects.md).
- Необязательный блок `finance` содержит суммы, валюты и сведения для сверки. Чистое начисление мерчанту берите из `finance.merchantAmount`, а не из `receivedAmountUsd`.
- `paidAt` — необязательная дата в ISO 8601. Сервис добавляет её для `COMPLETED` у TryBit, когда провайдер вернул корректное время завершения.
- Фильтруйте записи по своему `project`. Зачисляйте платёж при `COMPLETED` идемпотентно по паре `(project, id)`.

[Контракт платежей](patch-20261125/api-update-20261125/payment-projects.md) · [Время оплаты](patch-20261128/api-update-20261128/payment-paid-at.md)

## Финансовая сверка

Внутренний `GET /payment/finance/movements` читает подтверждённые зачисления провайдеров. Используйте Redis для обычного получения событий, а этот маршрут — для перечитывания и сверки периода. [Условия доступа и пагинация](PS-001/api/changes.md) · [OpenAPI](PS-001/api/finance.openapi.json) · [JSON Schema события](PS-001/api/payment-event.schema.json)
