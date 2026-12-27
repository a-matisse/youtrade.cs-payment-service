# PS-008 · передача раунда 3

27.12.2026 · Standard · PS-008, main и HEAD `a9b3beefbb2c4d72c41641832ad997a432c62af7`. Границы diff и новых файлов как в [передаче 2](summary-2.md). Версия 44 файлов `344A7B4394C83642C026ECF60AC2AE4197A352BCF1318F7CE26D9DB9ED13F0DC` по [методике раунда 1](summary-1.md), раздел «Версия и проверки разработчика». Проверены обе копии qa4 и build3.

## Изменения после раунда 2

Подтверждена [регрессия R7](review-2.md). Относительно qa3 изменились только [нормализация](../../../../src/main/java/cs/youtrade/payment/finance/provider/InvoiceMovements.java), метод unconfirmed, и [проверка v2](../../../../src/test/java/cs/youtrade/payment/finance/FinanceGatewayHttpTest.java), метод trybitKeepsOriginalFiatAndRecognizesPaymentStates. В v2 failed даёт FAILED, canceled даёт CANCELLED, actual отсутствует в обоих случаях. [Опрос TryBit](../../../../src/test/java/cs/youtrade/payment/trybit/TrybitCancellationPollingTest.java), метод publishesCancellationWithoutWebhookAndDoesNotRepeatOnNextPoll, проверяет прежнее событие CANCELLED при обоих статусах.

## Проверки этой версии

- Повторён [полный профиль](summary-1.md), раздел «Версия и проверки разработчика», с изолированными Postman и Redis, код 0. `target/ps008/qa4.log` и `target/ps008/qa4/target/surefire-reports/TEST-*.xml` — 209 тестов, 0 падений и ошибок, исключён только боевой TrybitLiveApiTest. Прошли 16 FinanceGatewayHttpTest, 11 TrybitCancellationPollingTest, 6 TrybitApiContractTest.
- `docker build --progress=plain -t payment-ps008:qa target/ps008/build3` с тестовым default.env, код 0, `target/ps008/build3.log`. Встроенный профиль без Redis и Postman, 195 тестов, 34 пропуска, падений нет. Запущен собранный JAR в контейнере без внешней сети, параллельное чтение v1 и v2 для одного счёта дало совпадение ID. Проверены три маршрута, конфигурация кошелька и HTTP 401/403, `target/ps008/parallel3.log`. Временные контейнеры удалены.
