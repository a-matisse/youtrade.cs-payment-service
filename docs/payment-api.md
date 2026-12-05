# API платёжного сервиса

Подключайтесь к внутреннему адресу `http://<payment-service-host>:17555`. Маршруты ниже доступны без заголовка `Authorization`. Во всех запросах необходим query-параметр `project`. Поддерживаются `lis-tm` и `twister-pay`.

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
- `amount` содержит выставленную сумму инвойса в USD. Фактически уплаченная сумма в событие не входит.
- `paidAt` — необязательная дата в ISO 8601. Сервис добавляет её для `COMPLETED` у TryBit, когда провайдер вернул корректное время завершения.
- Фильтруйте записи по своему `project`. Зачисляйте платёж при `COMPLETED` идемпотентно по паре `(project, id)`.

[Контракт платежей](patch-20261125/api-update-20261125/payment-projects.md) · [Время оплаты](patch-20261128/api-update-20261128/payment-paid-at.md)
