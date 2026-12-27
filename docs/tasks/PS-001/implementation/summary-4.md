# PS-001 · Исправление после ревью, раунд 4

Ветка `PS-001`, SHA основы и HEAD `f1c7222e752ea3207393c7461e63064819d0ab5c`. Закрыто замечание [review-3](review-3.md) о цикле между пакетом сверки и адаптерами. Проверяемая версия — рабочий diff `git diff HEAD` и новые файлы из `git ls-files --others --exclude-standard`, без прежних изменений в `docs/maintenance/2026-12/2026-12-11-agents-port/`. Коммита нет.

- `FinanceIdentity` перенесён в `util.finance` без изменения алгоритма. Оркестрация, адаптеры и сервисы уведомлений используют одну независимую утилиту. `finance.provider` больше не зависит от пакета оркестрации ни напрямую, ни транзитивно. [Утилита](../../../../src/main/java/cs/youtrade/payment/util/finance/FinanceIdentity.java) · [Проверка графа](../testing/results.md) (раздел «Повтор после review-3»)
- Для обоих синтетических инвойсов интеграционный тест теперь фиксирует прежнее значение `movementId` и проверяет его совпадение в HTTP и Redis. Контракты и настройки не изменены. [Регрессия стабильности](../../../../src/test/java/cs/youtrade/payment/trybit/TrybitApiContractTest.java) (тест `financeReadsRealLocalHttpAndAgreesWithOneVerifiedRedisEventPerProvider`)

Следующий шаг — независимое подтверждение исправления. [Проверка разработчика](../testing/results.md) (раздел «Повтор после review-3»).
