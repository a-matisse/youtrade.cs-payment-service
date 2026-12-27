# DMpay — задание разработчику Steam Top-Up

Проект twister-pay. Добавить DMPAY в PaymentMethod, клиент эквайринга, обработку события и меню СБП. Включать покупателям после обновления читателей потока и проверки HTTPS webhook в кабинете. Не менять расчёт и обработку Heleket. Сначала сохранить номер инвойса, цену заказа и конечную сумму RUB, выбранную ботом с его комиссией.

## Внутренний HTTP

Без Authorization, как в [основном контракте](../../../reference/payment-api.md).

- GET /payment/methods?project=twister-pay возвращает массив с DMPAY при включённом методе и полных реквизитах.
- GET /payment/rates?project=twister-pay&provider=DMPAY&method=SBP возвращает [те же шесть пар](../../PS-004/api/changes.md), без updatedAt. Курс предварительный.
- POST /payment/create/dmpay?project=twister-pay&id=order-42&amountRub=1000&method=SBP без тела. Метод SBP по умолчанию. ID из букв ASCII, цифр, точки, подчёркивания, дефиса и двоеточия, до 88 символов. Сумма в пределах условий кабинета с точностью до копейки. Пример 200 при курсе 100 RUB за USDT

```json
{"id":"order-42","type":"DMPAY","url":"https://example.org/pay","amountRub":1000,"amount":10,"quote":{"fromCurrency":"RUB","toCurrency":"USDT","rate":0.01,"source":"PROVIDER","updatedAt":"2026-12-22T10:00:00Z"}}
```

Сверять id, type, amountRub и HTTPS URL. Сохранять зафиксированный курс отдельно от цены заказа. amount — учётная стоимость RUB / rate провайдера с 12 знаками HALF_UP. quote.rate — обратный курс с 18 знаками HALF_UP. updatedAt при создании — момент фиксации курса.

POST /payment/refresh/dmpay?project=twister-pay&id=order-42 требует проектного Bearer через FinanceAccess. Пример 200 `{"id":"order-42","type":"DMPAY","status":"COMPLETED","providerStatus":"paid"}`. status отражает состояние в Redis после перехода, providerStatus — ответ DMpay. После подтверждения даже при pending или споре cancelled сохраняется COMPLETED. Проверка может опубликовать пропущенное событие. Начислять только через поток. Повторять не чаще раза в 5 секунд.

Ошибки 400 — параметры, 401/403 — токен, 409 — конфликт или закрытый счёт, 429 — частая проверка, 502 — неверный ответ провайдера, 503 — нет настройки, условий, привязки или временно недоступен сервис. При неопределённом исходе проверять прежний ID, не создавать новый. Срок хранения привязки по умолчанию 30 дней. При потере Redis необходима ручная сверка.

## Redis

Поток youtrade-payment, поле payload, [JSON Schema](../../PS-001/api/payment-event.schema.json). Фильтр project=twister-pay, type=DMPAY. Дедупликация по project и id. Проверять сохранённую сумму RUB по finance.customerAmount.amount, валюту RUB и paidAt по сроку заказа. Не применять USD-проверку Heleket или требование receivedAmountUsd. Сумма покрытия определяется исходной ценой заказа.

- pending не публикуется. expired и cancelled до оплаты дают CANCELLED. После expired может прийти поздний COMPLETED. Сохранить правила просроченных и заменённых заказов.
- paid даёт COMPLETED с paidAt из paid_at, finance.isFinal=false, providerInvoiceId и providerStatus, fees в RUB, conversion RUB→USDT и expectedMerchantAmount в USDT с оценкой по паритету USD. Принять оплату без ожидания CREDIT. Не вычитать комиссию повторно.
- credited первым даёт COMPLETED с merchantAmount и CREDIT/IN, movementId вместо ожидаемой суммы. Последующий credited не создаёт второй записи. Сверка периода DMpay не подключена. Отмена после paid требует ручной проверки по предупреждению DMpay dispute, автоматического списания нет.

При откате выключить TWISTER_PAY_DMPAY_ENABLED, оставить ключи и webhook до обработки открытых счетов. Проверить таймаут создания, повторы, позднюю оплату и поступление события до ответа HTTP.
