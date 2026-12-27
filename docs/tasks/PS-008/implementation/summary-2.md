# PS-008 · передача раунда 2

27.12.2026 · Standard · ветка PS-008, main и HEAD `a9b3beefbb2c4d72c41641832ad997a432c62af7`. Область `git diff HEAD` и все `git ls-files --others --exclude-standard` в src и docs/tasks/PS-008. Исходный proposal.md по-прежнему в индексе без изменений. 44 файла версии по [методике первого раунда](summary-1.md), раздел «Версия и проверки разработчика». SHA-256 `2840BE057DED496EAC8E0B313DD5A5AD45688C0399F0EF82322B4989D934CE2C` сверен с qa3.

## Исправления [R1–R6](review-1.md)

- R1. [DMpay](../api/providers.md), строка DMpay. Подтверждены отдельные квоты на ключ и до пяти активных ключей. [Настройка](../api/changes.md) требует отдельного ключа сверки того же владельца. Без него чтение закрыто. Ответ 429 на чтение блокирует только сверку.
- R2, R5. [StarsSource](../../../../src/main/java/cs/youtrade/payment/finance/provider/StarsSource.java), методы stars и transaction. Знаковый баланс и неотрицательные модули движений. При failed фактический дебет сопоставляется с отдельным сторно по sourceId без признания успешного вывода.
- R3. [DmpaySource](../../../../src/main/java/cs/youtrade/payment/finance/provider/DmpaySource.java), payment. Номинал остался в original, customer неизвестен. Redis без изменений.
- R4, R6. [InvoiceMovements](../../../../src/main/java/cs/youtrade/payment/finance/provider/InvoiceMovements.java), map и unconfirmed. Отдельный REFUND Heleket с фильтром, общий справочник состояний TryBit. [Номинал TryBit](../../../../src/main/java/cs/youtrade/payment/finance/provider/TrybitFinanceMapper.java) по amount_in_fiat и fiat_currency.

## Проверки

[Регрессии](../../../../src/test/java/cs/youtrade/payment/finance/FinanceGatewayHttpTest.java) входят в 16 тестов нового API. Выполнен полный профиль из [передачи 1](summary-1.md) в Docker с Postman и Redis, код 0. Свежие XML `target/ps008/qa3/target/surefire-reports/TEST-*.xml` и `target/ps008/qa3.log` — 209 тестов, 0 ошибок, 0 падений, пропущен только TrybitLiveApiTest. `docker build --progress=plain -t payment-ps008:qa target/ps008/build2` успешен, 195 тестов, 34 пропуска встроенного профиля, `target/ps008/build2.log`. Проверен запуск JAR без внешней сети с имитатором Heleket, совпадение ID при параллельном чтении v1 и v2, статусы 401/403 и привязка настроек, `target/ps008/parallel.log`. Все временные контейнеры удалены. Следующий шаг — повторное ревью и QA этой версии.
