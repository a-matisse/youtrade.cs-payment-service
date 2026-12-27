# PS-001 · Локальная проверка разработчиком

11.12.2026, ветка `PS-001`, проверено незакоммиченное рабочее дерево на основе `f1c7222e752ea3207393c7461e63064819d0ab5c`. JDK Corretto 25.0.4.1, Maven 3.9.16, Postman CLI 1.73.0. Это самопроверка разработчика, независимые ревью и QA не проводились.

| Проверка | Итог и границы |
| --- | --- |
| Maven с локальной симуляцией Heleket и TryBit | Код выхода 0. Из 59 тестов 58 прошли, 1 пропущен, ошибок и падений нет. Проверены старые маршруты и уведомления, раздельные суммы, права на проект, курсоры, пустая страница и повтор после 503. [Итог HTTP и Redis](../../../../target/surefire-reports/TEST-cs.youtrade.payment.trybit.TrybitApiContractTest.xml) · [Маршрут и курсоры](../../../../target/surefire-reports/TEST-cs.youtrade.payment.finance.FinanceControllerTest.xml) · [Согласованность схем](../../../../target/surefire-reports/TEST-cs.youtrade.payment.finance.FinanceSchemaContractTest.xml) |
| Postman на упакованном приложении | Код выхода 0. Пять запросов, пять групп проверок прошли. Получены `200` для трёх страниц, `401` без токена и `403` для чужого проекта. Сервис запущен на `127.0.0.1:18451`, зависимые API заменяет симуляция. [Коллекция](../../../../postman/collections/payment-finance/) |
| Симуляция провайдеров | По журналу локальных запросов Heleket получил `/v1/payment/list`, TryBit — `/v2/invoice/merchant/list` с `offset=0` и `offset=100`. Тест сравнил `movementId` в HTTP и в замоканной записи Redis для обоих провайдеров. [Контекст симуляции](../../../../postman/simulations/trybit.context.yaml) |
| Статические проверки | Синтаксический lint OpenAPI и lint коллекции завершились без замечаний. Оба JavaScript-мока прошли `node --check`. Рабочий diff, пробелы в новых файлах и локальные ссылки проверены. |

## Как повторить

В первом терминале запустите симуляцию из корня проекта. Во втором выполните Maven на JDK 25.

```powershell
postman simulation run postman/simulations/trybit.sim.yaml --port 18450 --no-history --output ndjson
mvn -B -ntp -o '-Dtrybit.test.base-url=http://localhost:18450/trybit/v2' package
```

Для коллекции запускайте собранный JAR в каталоге без боевого `.env`. Укажите `SERVER_ADDRESS=127.0.0.1`, `SERVER_PORT=18451`, отключите `TRYBIT_POLL_ENABLED`, используйте URL симуляции `http://localhost:18450/heleket/v1` и `http://localhost:18450/trybit/v2`. Для `lis-tm` используйте синтетические пары `test-merchant` / `test-heleket-key` и `test-shop` / `test-api-key` / `test-project-secret`. Укажите локальный `FINANCE_LIS_TM_TOKEN` и отдельный `FINANCE_CURSOR_SECRET` от 32 байт. Не подключайте настоящий Redis. Затем передайте тот же локальный токен как `finance_token`.

```powershell
postman collection run postman/collections/payment-finance --env-var 'finance_token=local-finance-fixture-token' --no-report-events
postman spec lint --issueType=syntax --no-report-events docs/tasks/PS-001/api/finance.openapi.json
postman collection lint postman/collections/payment-finance
```

## Не запускалось

- `TrybitLiveApiTest` пропущен намеренно. Он создаёт реальный инвойс. Не проверялись фактическая выдача Redis и живые потребители, внешний read-only offset TryBit, соответствие реальных финансовых значений выпискам и реальные возвраты. Governance lint Postman не запускался без входа. Деплоя и публикации в Postman не было. [Ограничения TryBit](../api/providers/trybit.md) · [Контракт Redis](../api/changes.md)

## Повтор после review-1

11.12.2026, 13:28 UTC+4. Ветка и SHA основы те же. Проверено состояние из [передачи, раунд 2](../implementation/summary-2.md) теми же командами на Corretto 25.0.4.1, Maven 3.9.16 и Postman CLI 1.73.0.

- Maven, код выхода 0 — 65 тестов, 64 прошли, один боевой тест пропущен. Для обоих провайдеров локальный HTTP-сервер подтвердил отдельный пул при пяти одновременных запросах сверки и создание/проверку платежа до освобождения занятых соединений сверки. Также исполнены два сценария `204 → 503 → успешный повтор с тем же курсором`. [Четыре HTTP-регрессии](../../../../target/surefire-reports/TEST-cs.youtrade.payment.finance.FinanceProviderHttpTest.xml)
- Полный JSON Schema 2020-12 проверен на прежних и новых событиях, включая положительный пример Telegram Stars и отклонение несовместимых полей. Валидатор добавлен только в test scope. [Отчёт о схеме](../../../../target/surefire-reports/TEST-cs.youtrade.payment.finance.FinanceSchemaContractTest.xml)
- Локальная Postman-коллекция — пять запросов и пять групп проверок без ошибок, код выхода 0. Syntax lint OpenAPI и lint коллекции без замечаний. Боевые вызовы, фактический Redis и независимые ревью и QA этого раунда не запускались.

## Повтор после review-2

11.12.2026, 13:51 UTC+4. Ветка `PS-001`, основа `f1c7222e752ea3207393c7461e63064819d0ab5c`, состояние из [передачи, раунд 3](../implementation/summary-3.md). Прогон по командам раздела «Как повторить». JDK 25.0.4.1, Maven 3.9.16 и Postman CLI 1.73.0.

- Maven завершился с кодом 0. Из 68 тестов 67 прошли, один боевой тест пропущен. Локальная симуляция Heleket показала последовательности [503, 200] и [503, 503] для `/payment/info` и единственный [503] для запроса создания. Регрессии проверили соответственно одну публикацию, отсутствие публикации и отсутствие повтора создания. [XML Surefire](../../../../target/surefire-reports/TEST-cs.youtrade.payment.trybit.TrybitApiContractTest.xml) · [Контекст симуляции](../../../../postman/simulations/trybit.context.yaml)
- Postman на собранном приложении — пять из пяти проверок, код 0. Локальные экземпляры остановлены.
- `jdeps --ignore-missing-deps -verbose:package -filter:none target/classes` завершился с кодом 0. В графе зависимостей пакетов `controller` достигает `finance`, из `finance` нет прямого или транзитивного пути к `controller`, а из общего `api` нет пути к обоим пакетам. Устаревшие классы перемещённых типов после сборки не обнаружены.

Боевые провайдеры, настоящий Redis и независимые ревью и QA этого раунда не проверялись. Новый прогон подтвердил локальное поведение, но не снял условия боевого включения.

## Повтор после review-3

11.12.2026, 14:29 UTC+4. Ветка `PS-001`, основа `f1c7222e752ea3207393c7461e63064819d0ab5c`, состояние из [передачи, раунд 4](../implementation/summary-4.md). Прогон по разделу «Как повторить» на JDK 25.0.4.1, Maven 3.9.16 и Postman CLI 1.73.0.

- Maven, код 0 — 68 тестов, 67 прошли, один боевой тест пропущен. Интеграционный тест сверил прежние `movementId` обоих провайдеров в HTTP и записи Redis. [XML Surefire](../../../../target/surefire-reports/TEST-cs.youtrade.payment.trybit.TrybitApiContractTest.xml)
- `jdeps --ignore-missing-deps -verbose:package -filter:none target/classes`, код 0. Сохранено ребро `finance → finance.provider`. Адаптеры обращаются к `util.finance`; обратного прямого или транзитивного пути к `finance` нет. Циклов через пакеты финансовой сверки в графе не обнаружено.
- Postman на собранном приложении — пять из пяти проверок, код 0. Симуляция и приложение остановлены. Настоящие провайдеры, Redis и независимая приёмка не запускались.

## Независимый локальный QA после review-4

11.12.2026, 14:46–14:51 UTC+4. Ветка `PS-001`, основа и HEAD `f1c7222e752ea3207393c7461e63064819d0ab5c`. Проверено незакоммиченное рабочее дерево из [передачи раунда 4](../implementation/summary-4.md), включая файлы вне индекса. Чистая копия без `.env` и старого `target/` собрана на Corretto 25.0.4.1 и Maven 3.9.16 в офлайн-режиме, с Postman CLI 1.73.0. До обновления документации QA побайтово сверены все 94 входных файла Maven, `src/`, `postman/` и `docs/tasks/PS-001/api/`. [Манифест SHA-256](../../../../target/ps001-independent-qa-20261211/inputs.sha256).

**Локальный QA пройден.** Исходный запуск остановился до сборки в `WindowsLinkSupport.getRealPath` при чтении `conf/security/java.security`. Простая копия JDK в `target/` не помогла. Временный диск `subst Q:` для каталога QA и `JAVA_TOOL_OPTIONS=-Djava.home=Q:\jdk -Djava.io.tmpdir=Q:\tmp` позволили запустить Maven и дочернюю JVM Surefire без изменения прав и конфигурации JDK. [Исходный отказ](../../../../target/ps001-independent-qa-20261211/initial-maven.log) · [Инструкция](../../../agent-instructions/operations/local-qa.md) (раздел «Если JVM не может разрешить путь к `java.security`»).

| Проверка | Результат |
| --- | --- |
| `mvn -B -ntp -o -Dtrybit.live-check=false test` | Код 0. Из 67 тестов 61 прошёл, 6 пропущены: 5 записей `TrybitApiContractTest` без URL и один боевой тест. [Журнал](../../../../target/ps001-independent-qa-20261211/baseline-alias.log) · [XML интеграционного класса без URL](../../../../target/ps001-independent-qa-20261211/surefire-baseline/TEST-cs.youtrade.payment.trybit.TrybitApiContractTest.xml) |
| `mvn -B -ntp -o -Dtrybit.live-check=false -Dtrybit.test.base-url=http://localhost:18450/trybit/v2 package` | Код 0. Из 68 тестов 67 прошли, 0 падений и ошибок. Выполнены все 6 случаев `TrybitApiContractTest`. Пропущен только `TrybitLiveApiTest`. В обоих запусках Maven использован заполненный локальный кэш через `-Dmaven.repo.local`. [Журнал](../../../../target/ps001-independent-qa-20261211/integration-maven.log) · [XML интеграции](../../../../target/ps001-independent-qa-20261211/work/target/surefire-reports/TEST-cs.youtrade.payment.trybit.TrybitApiContractTest.xml) |
| Критические регрессии HTTP и Redis | Для обоих провайдеров подтверждены неизменность `movementId` и совпадение в HTTP и событии, отсутствие записи из маршрута сверки, отдельный пул платежей и `204 → 503 →` успешный повтор с тем же курсором. Проверены прежние записи Telegram Stars, продолжение после пустой страницы, отклонение чужого проекта и подменённого курсора. [HTTP регрессии](../../../../target/ps001-independent-qa-20261211/work/target/surefire-reports/TEST-cs.youtrade.payment.finance.FinanceProviderHttpTest.xml) · [Курсоры и доступ](../../../../target/ps001-independent-qa-20261211/work/target/surefire-reports/TEST-cs.youtrade.payment.finance.FinanceControllerTest.xml) · [Схемы](../../../../target/ps001-independent-qa-20261211/work/target/surefire-reports/TEST-cs.youtrade.payment.finance.FinanceSchemaContractTest.xml) |
| Симуляция провайдеров и smoke-тест сборки | Запущена симуляция из README на `18450` и собранный JAR на `127.0.0.1:18451` только с синтетическими реквизитами. В логе симуляции есть запросы истории Heleket и TryBit с `offset=0` и `offset=100`, проверки принадлежности Heleket с ответами `503 → 200` и `503 → 503`, а также единственный `503` при создании инвойса. Postman выполнил пять запросов и пять проверок, все прошли (`200, 200, 200, 401, 403`), код 0. [Запросы к симуляции](../../../../target/ps001-independent-qa-20261211/simulation.log) · [Прогон коллекции](../../../../target/ps001-independent-qa-20261211/postman-collection.log) |
| Статические проверки | `jdeps --ignore-missing-deps -verbose:package -filter:none target/classes`, код 0. В графе зависимостей пакетов приложения нет циклов с участием `finance`, его подпакетов и `util.finance`. Синтаксические проверки OpenAPI и коллекции Postman, а также `node --check` для обоих JS-моков прошли. [Граф пакетов](../../../../target/ps001-independent-qa-20261211/jdeps-packages.log) |

После прогона приложение и симуляция остановлены, временный диск снят. Redis в Maven подменялся, а smoke-тест проверял только чтение HTTP. Боевой тест, настоящий Redis, реальные выписки, фактическая вторая страница и изоляция TryBit, а также совместимость действующих читателей Redis не проверялись. Это не снимает условия боевого включения из [плана](../architecture/plan.md) (критерии приёмки) и [контракта](../api/changes.md) (раздел «Redis»).
