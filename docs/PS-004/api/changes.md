# PS-004 — HTTP и Redis для Platega

Получатели контракта — внутренние клиенты платёжных проектов и читатели потока `youtrade-payment`. Существующие маршруты, старые события и сверка периода сохраняются. Новые операции используют внутренний адрес сервиса без заголовка `Authorization`, как прежнее создание инвойса. Маршруты требуют `project`.

## Котировки

```http
GET /payment/rates?project=twister-pay&provider=PLATEGA&method=SBP
```

Все три параметра обязательны. Успешный ответ — полный массив для одной пары «провайдер, способ оплаты». `rate` — число единиц `toCurrency` за одну единицу `fromCurrency`. Пример с фиктивной котировкой:

```json
[
  {"fromCurrency":"RUB","toCurrency":"USDT","rate":0.0105,"source":"PROVIDER","updatedAt":"2026-12-11T08:00:00Z"},
  {"fromCurrency":"RUB","toCurrency":"USD","rate":0.0105,"source":"ACCOUNTING_PARITY","updatedAt":"2026-12-11T08:00:00Z"},
  {"fromCurrency":"USDT","toCurrency":"USD","rate":1,"source":"ACCOUNTING_PARITY"},
  {"fromCurrency":"RUB","toCurrency":"RUB","rate":1,"source":"IDENTITY"},
  {"fromCurrency":"USD","toCurrency":"USD","rate":1,"source":"IDENTITY"},
  {"fromCurrency":"USDT","toCurrency":"USDT","rate":1,"source":"IDENTITY"}
]
```

`updatedAt` — время котировки Platega, а не время HTTP-запроса. Его нет у постоянных единичных пар. Учётная оценка не отслеживает рыночное отклонение USDT/USD. Маршрут не создаёт платежи и не меняет уже созданные счета. При `503` не заменяйте последний полученный массив пустым.

`400` означает неверный параметр или неподдерживаемый источник. Для известных провайдеров без поддержки котировок возвращается JSON `{"message":"Получение курсов для этого провайдера не поддерживается"}`, без вызова их API. `503` означает отсутствие реквизитов Platega для проекта или недоступность её котировки. Для чтения котировок URL возврата не нужны.

## Создание платежа

```http
POST /payment/create/platega?project=twister-pay&id=order-42&amountRub=1000&method=SBP
Content-Type: application/json

{"buyerEmail":"12345@telegram.org","buyerId":"12345"}
```

`buyerEmail` — стабильный идентификатор покупателя в формате e-mail. До запроса котировки сервис проверяет исходный домен на символы, которые удаляет UTS #46, и проверяет домен через ICU4J в непереходном режиме с проверкой контекста и двунаправленного текста. Unicode- и Punycode-формы проходят правила IDNA одного профиля. Например, `fixture@straße.de` и `fixture@xn--strae-oqa.de` передаются Platega в исходном виде. `buyerId` необязателен, если Platega не требует его для категории магазина. `amountRub` — положительная сумма в рублях с точностью до копейки. `id` — идентификатор заказа. Допустимы `SBP`, `CARD` и `CRYPTO`, по умолчанию `SBP`. [API ICU4J](https://unicode-org.github.io/icu-docs/apidoc/released/icu4j/com/ibm/icu/text/IDNA.html)

```json
{
  "id":"order-42", "amount":10.50, "type":"PLATEGA", "url":"https://checkout.example/form",
  "amountRub":1000,
  "quote":{"fromCurrency":"RUB","toCurrency":"USDT","rate":0.0105,"source":"PROVIDER","updatedAt":"2026-12-11T08:00:00Z"}
}
```

`amount` — учётный USD-эквивалент по зафиксированной котировке. Оплату нужно открыть по `url`. `400` — неверные параметры. `503` — нет настроенного кабинета, обязательных HTTPS URL возврата или котировки, либо временно недоступна запись привязки счёта в Redis. `502` — ошибка запроса или ответа Platega при создании счёта. При неопределённом результате не повторяйте создание автоматически.

Для Heleket и TryBit поведение без `method` прежнее, явный `CRYPTO` эквивалентен его отсутствию. Другой, пустой или неизвестный метод даёт `400` до обращения к провайдеру. `GET /payment/methods` остаётся массивом и включает `PLATEGA` только в настроенном проекте.

Запрет U+1806 применяется к декодированному домену. Адреса с доменами `ᠠ᠆ᠡ.example` и `xn--c6e5ce.example` получают `400` до запроса котировки.

## Redis

Поток `youtrade-payment`, поле записи `payload`. `type: PLATEGA` обозначает нового провайдера. `amount` остаётся учётной суммой в USD. `finance.customerAmount` передаёт подтверждённую исходную сумму в RUB и её учётный эквивалент с `valuationSource: PLATEGA.RUB_USDT_PARITY`. Курс зафиксирован на момент выставления счёта. Не считать учётную сумму фактической оплатой в USD или чистым зачислением в USDT.

Для `PLATEGA COMPLETED` поле `paidAt` содержит время получения первого успешно опубликованного `CONFIRMED` в UTC. Событие `CANCELLED` публикуется без `paidAt` и `finance.customerAmount`. Провайдер может прислать подтверждение после отмены. Потребитель сохраняет идемпотентность по `(project, id)`, даже при повторной доставке записей самого Redis.

`receivedAmountUsd`, `finance.merchantAmount` и финансовое движение Platega не публикуются без подтверждённого источника. `fees: null` означает неизвестные удержания. [Схема события](../../PS-001/api/payment-event.schema.json) · [Финансовый контракт](../../PS-001/api/changes.md)

## Порядок включения Platega

1. Сначала обновить читателей для соответствующего проекта. Для `twister-pay` это `steam-topup`, для `lis-tm` — `youtrade.cs-lis-tm`. Оба должны распознавать `PLATEGA` и принимать события этого провайдера без `receivedAmountUsd`. Входные суммы для обработки — учётное `amount` и подтверждённое `finance.customerAmount`. Проверить `COMPLETED`, `CANCELLED` и повторную доставку.
2. Настроить публичный HTTPS callback для мерчанта и проверить пересылку `/webhook/platega/{project}` в Payment Service.
3. После проверки читателя и callback включить выдачу счёта для этого проекта. Для второго проекта выполнить ту же последовательность независимо.
