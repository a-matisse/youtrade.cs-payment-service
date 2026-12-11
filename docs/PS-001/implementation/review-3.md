# PS-001 · Независимое ревью, раунд 3

**Итог: требуется исправление границы пакетов.** Оба замечания из [review-2](review-2.md) по повтору Heleket и циклу с HTTP-пакетом закрыты. Ниже — отдельное замечание по циклу внутри финансовой сверки. Разработчику — разорвать цикл; QA — повторить затронутые проверки на новой версии.

## Проверенная версия

Ветка `PS-001`, основа и HEAD `f1c7222e752ea3207393c7461e63064819d0ab5c`. Проверены `git diff HEAD` и новые файлы задачи по [передаче](summary-3.md) (стр. 3–8), без `docs/main/` и без оценки посторонних изменений правил. Снимок до записи отчёта: 28 отслеживаемых изменений и 61 новый файл вне `docs/main/`. SHA-256 манифеста: `97ab3df8ec817aa366d2de81ca46f1f4c76ea8118a50f16b707122010af2f646` (сортировка путей PowerShell, относительный путь и SHA-256 содержимого в нижнем регистре либо `DELETED`, UTF-8, LF с финальным переводом строки).

## Замечание

**[P2] Разорвите цикл между сверкой и адаптерами.** [FinanceHistory](../../../src/main/java/cs/youtrade/payment/finance/FinanceHistory.java) (стр. 7–8, 24–29) использует SPI из `finance.provider`, а оба адаптера импортируют `FinanceIdentity` из пакета оркестрации: [Heleket](../../../src/main/java/cs/youtrade/payment/finance/provider/HeleketFinanceProvider.java) (стр. 5, 28–34) и [TryBit](../../../src/main/java/cs/youtrade/payment/finance/provider/TrybitFinanceProvider.java) (стр. 5, 25–31). Адаптеры и оркестрацию нельзя выделить в независимые компоненты в текущих границах пакетов. Это не цикл Spring-бинов. Вынесите вычисление идентификаторов в независимый пакет, доступный обеим сторонам, не меняя значения идентификаторов. [Запрет циклических зависимостей](../../../AGENTS.md) (стр. 72).

## Проверки и ограничения

- [Стратегия повтора](../../../src/main/java/cs/youtrade/payment/util/communication/ReadOnlyPostRetryStrategy.java) (стр. 15–29) и [настройка клиента](../../../src/main/java/cs/youtrade/payment/util/heleket/HeleketCommunicationEndpoint.java) (стр. 35–49, 66–76, 87–94) подтверждают ограничение повтора запросом проверки. В существующем [отчёте Surefire](../../../target/surefire-reports/TEST-cs.youtrade.payment.trybit.TrybitApiContractTest.xml) есть оба сценария 503 на проверке и сценарий без повтора создания; это [прогон разработчика](../testing/results.md) (стр. 41–47).
- Независимый `jdeps --ignore-missing-deps -verbose:class -filter:none target/classes` завершился успешно. Обратного пути из `finance` в `controller` нет, но подтверждены рёбра `FinanceHistory → FinanceProvider` и `HeleketFinanceProvider/TrybitFinanceProvider → FinanceIdentity`. После исправления повторить проверку графа и тест стабильности `movementId` в HTTP и Redis. Новое правило в AGENTS.md не требуется.
- `git diff --check` от основы, `git diff --no-index --check -- NUL <файл>` для 61 нового файла и `node --check` для обоих JS-моков — без замечаний. Независимый `mvn -B -ntp -o test` на Corretto 25.0.4.1 и Maven 3.9.16, код 1: `AccessDeniedException` на `conf/security/java.security` до сборки. В существующих XML 68 тестов: 67 без падений, один боевой пропущен. Локальная симуляция, боевые провайдеры и настоящий Redis независимо не запускались. Условия включения сохраняются: [TryBit](../api/providers/trybit.md) (стр. 17), [Redis](../api/changes.md) (раздел «Redis»).
