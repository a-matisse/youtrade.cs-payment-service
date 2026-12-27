# PS-006 · MoneyMath · Раунд 3

База main и HEAD 90aab1fe881d7d7f81e503a84cedc83cf431025b. Передача — git diff от базы и все пути git ls-files --others --exclude-standard. К [раунду 2](summary-2.md) добавлены [ревью](review-2.md) и эта сводка. R3 закрыт во втором раунде.

## Исправления

- R1. При переполнении показателя степени парсер возвращал null. [Валидация](../../../../src/main/java/cs/youtrade/payment/finance/provider/FinanceFields.java) (стр. 55–64) допускает отсутствие поля и JSON null. Переданное значение должно пройти разбор и проверку точности. [Trybit и Heleket](../../../../src/test/java/cs/youtrade/payment/trybit/TrybitPaymentTest.java) (стр. 90–114) проверяют 1E-2147483648 и отсутствие записи в Redis. [История](../../../../src/test/java/cs/youtrade/payment/finance/PaymentFinanceEventTest.java) (стр. 47–56) сохраняет прежнее чтение.
- R2. Порог разбора истории ошибочно применялся к исходному масштабу выплаты. [DMpay](../../../../src/main/java/cs/youtrade/payment/service/dmpay/DmpayRates.java) (стр. 23, 59–74) ограничивает длину мантиссы 256 цифрами, проверяет точное значение и ограничивает шаг масштабом учёта. [Регрессия](../../../../src/test/java/cs/youtrade/payment/dmpay/DmpayContractTest.java) (стр. 217–234) проверяет масштабы 21, 31, 60, refresh и повтор с масштабом 20. [Защита размера](../../../../src/test/java/cs/youtrade/payment/service/dmpay/DmpayRatesTest.java) (стр. 16–21) проверена отдельно.

## Проверка версии

[До исправления](../../../../target/ps006red3/qa.log) (стр. 277–282) упали 4 из 13 сценариев. Повторена [команда раунда 1](summary-1.md) (раздел «Проверки разработчика») с Postman и Redis. Все 125 файлов src совпали по SHA-256 с [копией](../../../../target/ps006r3/work/src/). Код 0, [журнал](../../../../target/ps006r3/qa.log) (стр. 559–562) и [16 XML](../../../../target/ps006r3/work/target/surefire-reports/) подтверждают 191 успешный сценарий из 192, без ошибок и падений. Пропущен только боевой TrybitLiveApiTest.

Выпуск отложен до [подтверждения потребителей](../api/changes.md) (раздел «Поручение потребителям до выпуска PS-006»). Предельные значения проверены локально. Их фактическое использование провайдерами не подтверждено.
