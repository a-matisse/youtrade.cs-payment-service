# PS-001 · Исправление по review-3

Разорван цикл между пакетом сверки и адаптерами. `FinanceIdentity` перенесён в независимый `util.finance` без изменения расчёта. Контракты HTTP и Redis не менялись. [Замечание](../implementation/review-3.md) (раздел «Замечание») · [Утилита идентификаторов](../../../../src/main/java/cs/youtrade/payment/util/finance/FinanceIdentity.java).

- `jdeps` подтвердил отсутствие обратного пути от адаптеров к пакету оркестрации. [Отчёт](../testing/results.md) (раздел «Повтор после review-3»).
- Для Heleket и TryBit интеграционный тест сверил прежнее значение `movementId` в HTTP и Redis. Maven — 67 тестов прошли, один боевой пропущен. Postman — пять из пяти. [Регрессия](../../../../src/test/java/cs/youtrade/payment/trybit/TrybitApiContractTest.java) (тест `financeReadsRealLocalHttpAndAgreesWithOneVerifiedRedisEventPerProvider`) · [Результаты](../testing/results.md) (раздел «Повтор после review-3»).
- Работа передана на повторное ревью в `PS-001` без коммита. В этом раунде не было боевых вызовов, проверки настоящего Redis или независимой приёмки. [Передача](../implementation/summary-4.md).
