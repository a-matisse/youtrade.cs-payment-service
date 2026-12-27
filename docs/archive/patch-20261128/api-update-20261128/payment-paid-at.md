# Время оплаты в событиях Redis

В потоке `youtrade-payment` в JSON-поле записи `payload` появилось необязательное поле `paidAt`. Сервис добавляет его для `TRYBIT` со статусом `COMPLETED`, когда запрос к API провайдера возвращает корректный `date_finished`. Значение передаётся в ISO 8601. Для времени без часового пояса сервис использует UTC по аналогии с другими датами в ответе TryBit. [Ответ API TryBit](https://docs.trybit.com/api-reference-v2/invoice-information)

```json
{"project":"lis-tm","id":"order-42","amount":100.25,"type":"TRYBIT","status":"COMPLETED","paidAt":"2026-11-28T14:15:16.123456Z"}
```

Поле отсутствует в событиях Heleket, старых записях, событиях `PENDING` и `CANCELLED`, а также при пустом или некорректном `date_finished`. Heleket не передаёт время оплаты в документированном webhook. [Поля webhook Heleket](https://doc.heleket.hk/methods/payments/webhook)

`amount` по-прежнему содержит выставленную сумму инвойса в USD. Фактически уплаченная сумма доступна у провайдеров отдельно в `payment_amount_usd` для Heleket и `amount_paid_usd` для TryBit.

Потребителям, включая `youtrade.cs-lis-tm`, следует читать `paidAt` как необязательную дату. Повторную доставку продолжайте обрабатывать идемпотентно по паре `(project, id)`. HTTP-маршруты и формат webhook провайдеров сохраняются. [Контракт платёжных событий](../../patch-20261125/api-update-20261125/payment-projects.md)
