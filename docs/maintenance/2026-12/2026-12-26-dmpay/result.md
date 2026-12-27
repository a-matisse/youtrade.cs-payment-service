# DMpay · пропуск оплаты и автоматическая сверка

Payment Service main 49c06d2, локальный Steam Top-Up ST-030 cb94bbb. Версии production и состояние кошелька не проверены. Код и финансовые данные не менялись.

## Проверки 26.12.2026 UTC

| Источник | Наблюдение |
| --- | --- |
| Два GET /v1/payments/0cf66441-eff7-4ae5-8098-55043b158e85 | twister-pay:271c36d6-5b98-494a-867c-42f9778d6829, создан 14:26:15, paid 14:29:09, срок до 15:26:15. По [контракту](../../../tasks/PS-005/api/changes.md) (стр. 28) достаточно paid. |
| GET Redis по [ключу](../../../../src/main/java/cs/youtrade/payment/service/InvoiceKeys.java) (стр. 11–21) для этого заказа | ISSUED, V2. Совпали ID, сумма RUB, комиссия, курс, net, время создания и истечения. Проверена разность суммы и комиссии с payout. Это сравнение полей, не запуск Java-валидатора. |
| XRANGE youtrade-payment с 14:26:00 до 16:09:37.966 UTC, COUNT 100 | 0 записей. Удаление истории или откат Redis не исключены. |

Подтверждено расхождение DMpay и Redis. Потеря события потребителем не доказана. В показанных логах последняя ошибка TLS предшествует созданию счёта. Проверить доставки DMpay и журналы прокси после 14:29 UTC. После проверки отсутствия зачисления оператору выполнить [refresh](../../../tasks/PS-005/api/changes.md) (стр. 19) с внутренним UUID, сверить событие и единственное зачисление. В расследовании refresh не вызывался.

[Поручение Steam Top-Up](steam-topup.md) содержит требования к сверке ранее выданных и новых счетов, ограничения и критерии приёмки.

## Почему возможен пропуск

1. Payment Service не опрашивает DMpay по таймеру. Вебхук и явный refresh сходятся на проверке и публикации в Redis. См. [описание интеграции](../../../tasks/PS-005/api/providers/dmpay.md) (стр. 5) и [сервис](../../../../src/main/java/cs/youtrade/payment/service/dmpay/DmpayPaymentService.java) (стр. 71–108).
2. При успешной выдаче ссылки Steam Top-Up сохраняет PENDING без reconciliationAt. При неизвестном результате создания назначает проверку через 5 секунд. См. [реестр](../../../../../steam-topup/src/main/java/cs/youtrade/steamtopup/payments/service/PaymentLedger.java) (стр. 158–174) и [счёт](../../../../../steam-topup/src/main/java/cs/youtrade/steamtopup/payments/entity/PaymentInvoice.java) (стр. 99–104, 123–128, 140–152).
3. [Выборка](../../../../../steam-topup/src/main/java/cs/youtrade/steamtopup/payments/repository/InvoiceRepository.java) (стр. 69–71) исключает NULL. Только [задача сверки](../../../../../steam-topup/src/main/java/cs/youtrade/steamtopup/sales/job/PaymentReconciliationJob.java) (стр. 31–46) вызывает refresh при отсутствии принятого архивного события. При истечении срока без свидетельства перевода [реестр](../../../../../steam-topup/src/main/java/cs/youtrade/steamtopup/payments/service/PaymentLedger.java) (стр. 565–580) завершает сверку. Если вебхук пропущен, обычный счёт может истечь без запроса статуса.
4. Для уже опубликованной оплаты повторный refresh не создаёт второе событие. [Скрипт Redis](../../../../src/main/resources/redis/platega-publish.lua) (стр. 26–48) и [HTTP-клиент](../../../../../steam-topup/src/main/java/cs/youtrade/steamtopup/integrations/client/AcquiringClient.java) (стр. 96–102). Проверять также архив и зачисление.

## Диагностика и предотвращение

В присланном логе 25.12 17:53:06 и 26.12 08:22:00 UTC Tomcat отклонил TLS ClientHello до HTTP. Отправитель неизвестен. Сверить попытки доставки с HTTPS-прокси и [настройками вебхука](../../../../README.md) (стр. 155–169). По исходному UUID сопоставить статус DMpay, привязку Redis, событие, историю, payment_invoice, order_payment и кошелёк. До сверки исключить ручное повторное начисление.

Предложение для Steam Top-Up — назначать ограниченную по квотам сверку PENDING и последнюю проверку перед закрытием с обработкой поздней оплаты. [Тест таймаута](../../../../../steam-topup/src/test/java/cs/youtrade/steamtopup/sales/HttpSimulationDmpayTest.java) (стр. 187–209) проверяет неизвестный исход создания. Нужен отдельный сценарий успешной выдачи без вебхука, затем поздний дубль и ровно одно зачисление. Тесты не запускались.
