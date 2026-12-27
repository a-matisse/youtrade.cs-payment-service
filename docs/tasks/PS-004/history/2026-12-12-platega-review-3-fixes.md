# Исправления третьего ревью Platega

В рабочей ветке `PS-004` исправлены три замечания ревью на основе `5c8d25f95a0efe8865ba05a3c4cb300fed286f8b`. [Замечания](../implementation/review-3.md) · [Передача раунда 4](../implementation/summary-4.md).

- Некорректный `buyerEmail` даёт `400` до запроса котировки. Сервис проверяет локальную часть и доменные метки без сетевого запроса. Принятый адрес передаётся Platega в исходном виде. [Проверка в сервисе](../../../../src/main/java/cs/youtrade/payment/service/platega/PlategaPaymentService.java) (стр. 41–53, 141–160) · [Регрессии HTTP](../../../../src/test/java/cs/youtrade/payment/platega/PlategaHttpContractTest.java) (стр. 189–205).
- Схема `PLATEGA CANCELLED` запрещает `finance.customerAmount`. Событие по отменённому счёту теперь нельзя выдать за подтверждение оплаченной суммы при проверке схемой. [Схема](../../PS-001/api/payment-event.schema.json) (стр. 142–149) · [Регрессия схемы](../../../../src/test/java/cs/youtrade/payment/finance/FinanceSchemaContractTest.java) (стр. 97–114).
- Реквизиты вебхука проверяет адаптер Platega до передачи уведомления в сервис. Сервис получает проверенный UUID мерчанта и обрабатывает состояние счёта. [Адаптер](../../../../src/main/java/cs/youtrade/payment/util/platega/PlategaWebhookAuthenticator.java) (стр. 15–30) · [Маршрут](../../../../src/main/java/cs/youtrade/payment/controller/platega/PlategaController.java) (стр. 41–53).

Прошёл 101 из 102 тестов Maven, в том числе 25 HTTP-сценариев Platega и 6 сценариев на Redis 7. Боевой тест TryBit пропущен. Docker-сборка и проверка запуска JAR прошли. [Отчёт раунда 4](../testing/results.md) (раздел «Повторная проверка, раунд 4»).

Независимое ревью и проверка с рабочим кабинетом остаются открытыми. [Передача](../implementation/summary-4.md) (раздел «Проверки и передача»).
