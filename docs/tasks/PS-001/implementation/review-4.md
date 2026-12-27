# PS-001 · Независимое ревью, раунд 4

**Итог: замечание о цикле закрыто, новых подтверждённых дефектов нет.** Передать QA то же рабочее дерево. Ревью не заменяет независимый прогон и не снимает ограничения боевого включения.

## Проверенная версия

Ветка `PS-001`, основа и HEAD `f1c7222e752ea3207393c7461e63064819d0ab5c`. Проверены `git diff HEAD` и новые файлы из `git ls-files --others --exclude-standard` по [передаче](summary-4.md) (стр. 3–8), без `docs/maintenance/2026-12/2026-12-11-agents-port/` и без оценки изменений правил за пределами задачи. До записи отчёта: 28 отслеживаемых изменений и 65 новых файлов вне `docs/maintenance/2026-12/2026-12-11-agents-port/`. SHA-256 манифеста: `fa51717123cdc90a148c8e43b5364abb27f7a02a3d8dc0d0857e5d22914cf63b` (сортировка путей PowerShell, относительный путь и SHA-256 содержимого в нижнем регистре либо `DELETED`, UTF-8, LF с финальным переводом строки).

## Проверки

- Цикл из [review-3](review-3.md) (стр. 11) устранён. [Оркестрация](../../../../src/main/java/cs/youtrade/payment/finance/FinanceHistory.java) (стр. 7–10) по-прежнему использует SPI. Адаптеры [Heleket](../../../../src/main/java/cs/youtrade/payment/finance/provider/HeleketFinanceProvider.java) и [TryBit](../../../../src/main/java/cs/youtrade/payment/finance/provider/TrybitFinanceProvider.java) (в обоих стр. 3–7) используют независимую [утилиту](../../../../src/main/java/cs/youtrade/payment/util/finance/FinanceIdentity.java) (стр. 1–14). Независимый `jdeps --ignore-missing-deps -verbose:package -filter:none target/classes` завершился с кодом 0. Обход графа не обнаружил циклов между пакетами проекта, в частности пути `finance.provider → finance`. Старого скомпилированного `FinanceIdentity` в пакете оркестрации нет.
- Независимый расчёт SHA-256 для двух тестовых инвойсов по [формуле идентификатора](../../../../src/main/java/cs/youtrade/payment/util/finance/FinanceIdentity.java) (стр. 20–41) совпал с обоими [фиксированными значениями](../../../../src/test/java/cs/youtrade/payment/trybit/TrybitApiContractTest.java) (стр. 287–294). Тест проверяет те же значения в HTTP и Redis. В [существующем XML Surefire](../../../../target/surefire-reports/TEST-cs.youtrade.payment.trybit.TrybitApiContractTest.xml) этот сценарий выполнен; это [прогон разработчика](../testing/results.md) (стр. 51–57).
- `git diff --check HEAD`, проверка 65 новых файлов через `git diff --no-index --check -- NUL <файл>` и `node --check` для обоих JS-моков — без замечаний.
- Независимый `mvn -B -ntp -o test` на Corretto 25.0.4.1 и Maven 3.9.16 завершился до сборки, код 1: `AccessDeniedException` при загрузке `conf/security/java.security`. Повтор с повышением доступа недоступен. В существующих XML 68 тестов: 67 без ошибок и падений, один боевой тест пропущен. Независимые прогоны локальной симуляции, Postman и настоящего Redis не выполнялись.

## Передача и ограничения

QA — повторить локальную симуляцию и Maven на проверенном состоянии по [командам разработчика](../testing/results.md) (стр. 12–26), проверить выполнение сценария стабильности идентификаторов по свежему Surefire. До боевого включения остаются read-only проверка реальной второй страницы и изоляции TryBit, а также совместимость читателей общего Redis Stream: [TryBit](../api/providers/trybit.md) (стр. 17), [Redis](../api/changes.md) (стр. 9–11). Новое правило в AGENTS.md не требуется: [запрет циклов уже есть](../../../agent-instructions/engineering/architecture.md); при повторении регрессии полезнее автоматизировать проверку графа в CI.
