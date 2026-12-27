# API платёжного сервиса

Подключайтесь к внутреннему адресу `http://<payment-service-host>:17555`. Определение методов, котировки и создание счетов не требуют заголовка `Authorization`. Финансовая сверка требует проектный Bearer-токен. Во всех запросах необходим query-параметр `project`. Поддерживаются `lis-tm` и `twister-pay`.

## Сверка кошельков

GET `/payment/finance/capabilities`, `/payment/finance/balances` и `/payment/finance/v2/movements` используют тот же проектный Bearer. [Договор PS-008](../tasks/PS-008/api/changes.md) · [OpenAPI и примеры](../tasks/PS-008/api/finance.openapi.json). Существующая история v1 и события работают по прежнему договору.

## Доступные способы оплаты

```http
GET /payment/methods?project=twister-pay
```

HTTP `200` возвращает массив доступных способов, например `["HELEKET"]`. Если нет доступных способов, вернётся `[]`. [Новые счета Trybit отключены](../tasks/PS-007/api/changes.md) для всех проектов.

## Точность

Для новых счетов действует [контракт PS-006](../tasks/PS-006/api/changes.md). Учётные суммы помещаются в NUMERIC(40,20). Расчётные оценки округляются HALF_EVEN, поступления передаются без округления. Читайте денежные числа и строки как десятичные значения. Сравнивайте по числу, независимо от конечных нулей. При повторной обработке ранее выданных счетов сохраняется их версия расчёта.

## Котировки

`GET /payment/rates?project=twister-pay&provider=PLATEGA&method=SBP` возвращает полный массив котировок для выбранного метода. Включены учётный RUB→USD и единичные пары. Котировки поддерживают [Platega](../tasks/PS-004/api/changes.md) и [DMpay](../tasks/PS-005/api/changes.md). Для остальных провайдеров возвращается `400`.

## Создание платежа

Для twister-pay доступен [DMpay по СБП](../tasks/PS-005/api/changes.md). Создание через POST /payment/create/dmpay, проверка через POST /payment/refresh/dmpay. При paid используйте сумму RUB и ожидаемое поступление из finance.expectedMerchantAmount. Учётные USD и курс передаются [с точностью до 20 дробных знаков](../tasks/PS-006/api/changes.md).

```http
POST /payment/create/heleket?project=twister-pay&id=order-42&amount=100.25
```

Для Heleket все параметры передаются в query, тело запроса пустое. `id` — ID заказа в вызывающем сервисе. `amount` — положительная десятичная сумма в USD. Допустимо опустить `method` или указать `CRYPTO`. При HTTP `200` отправьте пользователя по ссылке `url`.

```json
{"id":"order-42","amount":100.25,"type":"HELEKET","url":"https://pay.example.com/INVOICE_ID"}
```

| HTTP | Причина |
| --- | --- |
| `400` | Ошибка параметров, включая отсутствующий или неизвестный `project`, либо отказ Heleket при создании |
| `502` | Некорректная сумма в ответе Heleket |
| `503` | Провайдер не настроен или создание отключено, включая `POST /payment/create/trybit` |

Для Platega используйте `POST /payment/create/platega` с суммой `amountRub` в RUB. При отсутствии `method` используется `SBP`. Ссылка выдаётся вместе с зафиксированной котировкой и учётным USD-эквивалентом. [Запрос и ответ Platega](../tasks/PS-004/api/changes.md)

## Результат оплаты

Читайте Redis Stream `youtrade-payment`. Поле записи `payload` содержит JSON.

```json
{"project":"twister-pay","id":"order-42","amount":100.25,"type":"TRYBIT","status":"COMPLETED","paidAt":"2026-11-28T14:15:16.123456Z"}
```

- `status` принимает значения `PENDING`, `COMPLETED` и `CANCELLED`.
- Для Heleket и TryBit `amount` содержит выставленную сумму инвойса в USD. При подтверждённой оплате фактически уплаченная клиентом USD-сумма приходит отдельным числом `receivedAmountUsd`.
- Отдельный вариант `type: TELEGRAM` публикуется другим сервисом. В нём `amount` — число Stars, а не USD, и финансовых полей провайдера нет. События без `project` относятся к `lis-tm` по [прежнему контракту](../archive/patch-20261125/api-update-20261125/payment-projects.md).
- Необязательный блок `finance` содержит суммы, валюты и сведения для сверки. Чистое начисление мерчанту берите из `finance.merchantAmount`, а не из `receivedAmountUsd`.
- `paidAt` — необязательная дата в ISO 8601. У TryBit это время завершения от провайдера. У Platega это время получения первого успешно обработанного `CONFIRMED`, а не банковское время оплаты. Для Platega `amount` — учётная сумма в USD. Исходная подтверждённая сумма хранится в `finance.customerAmount`. [Контракт Platega](../tasks/PS-004/api/changes.md)
- Фильтруйте записи по своему `project`. Зачисляйте платёж при `COMPLETED` идемпотентно по паре `(project, id)`.

[Контракт платежей](../archive/patch-20261125/api-update-20261125/payment-projects.md) · [Время оплаты](../archive/patch-20261128/api-update-20261128/payment-paid-at.md)

## Финансовая сверка

Внутренний `GET /payment/finance/movements` читает подтверждённые зачисления провайдеров. Используйте Redis для обычного получения событий, а этот маршрут — для перечитывания и сверки периода. [Условия доступа и пагинация](../tasks/PS-001/api/changes.md) · [OpenAPI](../tasks/PS-001/api/finance.openapi.json) · [JSON Schema события](../tasks/PS-001/api/payment-event.schema.json)
