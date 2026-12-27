# PS-004 — проверки разработчика

11.12.2026, ветка `PS-004`, рабочее дерево на основе `5c8d25f95a0efe8865ba05a3c4cb300fed286f8b`. JDK Corretto 25.0.4.1, Maven 3.9.16, Redis 7 и локальная Postman-симуляция. [Манифест SHA-256](../../../../target/ps004-qa/inputs.sha256) подтверждает совпадение 98 входов Maven в рабочей копии, копии под временным диском и Docker-контексте. Независимое ревью и независимый QA не выполнялись.

| Проверка | Результат |
| --- | --- |
| Maven, симуляция Platega и прежних провайдеров, настоящий Redis | Код 0. 83 теста, 82 прошли, ошибок и падений нет. Пропущен только боевой `TrybitLiveApiTest`. [Журнал Maven](../../../../target/ps004-qa/maven-test.log), строки 292–295. |
| HTTP Platega | 11 тестов без пропусков. RUB→USD для СБП, все три единичные пары, один внешний запрос на пакет, явный отказ для других провайдеров, все три кода и дефолт, изоляция кабинетов, обязательные поля создания, фиксация курса и проверки вебхука. [XML](../../../../target/ps004-qa/work/target/surefire-reports/TEST-cs.youtrade.payment.platega.PlategaHttpContractTest.xml) |
| Redis 7 | `redis-cli ping` вернул `PONG` до прогона. Все три сценария прошли. Проверены параллельные повторы, позднее подтверждение, запоздалая отмена и восстановление после ошибки записи потока. [XML](../../../../target/ps004-qa/work/target/surefire-reports/TEST-cs.youtrade.payment.platega.PlategaRedisIntegrationTest.xml) |
| Прежняя симуляция | Все 6 сценариев Heleket и TryBit выполнены. [XML](../../../../target/ps004-qa/work/target/surefire-reports/TEST-cs.youtrade.payment.trybit.TrybitApiContractTest.xml) |
| Docker | `docker build` завершился с кодом 0. В образе Maven выполнил 73 из 82 тестов, ошибок и падений нет. Пропуски без параметров внешней локальной инфраструктуры — 5 сценариев Heleket/TryBit, 3 теста Redis, 1 боевой тест. Все 11 HTTP-проверок Platega выполнены. Из JAR проверены конфигурация кабинета в одном проекте, отсутствие в другом, явный `400` для TryBit и `503` при недоступной котировке. [Smoke](../../../../target/ps004-docker-smoke.txt) · [XML Platega в образе](../../../../target/ps004-docker-surefire/TEST-cs.youtrade.payment.platega.PlategaHttpContractTest.xml) |

## Воспроизведение

1. Поднять отдельный Redis с портом только на loopback и дождаться `PONG`.

   ```powershell
   docker run --rm --detach --name codex-ps004-platega-redis --publish 127.0.0.1:36547:6379 redis:7-alpine
   docker exec codex-ps004-platega-redis redis-cli ping
   ```

2. В отдельном терминале запустить существующую симуляцию, затем Maven. В Platega HTTP-фикстура запускается из самого теста.

   ```powershell
   postman simulation run postman/simulations/trybit.sim.yaml --port 36548 --no-history --output ndjson
   ```

   ```powershell
   mvn -B -ntp -o '-Dtrybit.live-check=false' '-Dplatega.test.redis.port=36547' '-Dtrybit.test.base-url=http://127.0.0.1:36548/trybit/v2' test
   ```

   Прямой Maven в OneDrive остановился до компиляции с `AccessDeniedException` на `java.security`. Для проверенного запуска использованы копия входов без рабочего `.env`, временное отображение `P:` и заполненный кэш Maven через `-Dmaven.repo.local`. Применена [инструкция проекта](../../../agent-instructions/operations/local-qa.md), раздел «Если JVM не может разрешить путь к java.security».

3. Для Docker скопировать в отдельный контекст только `Dockerfile`, `pom.xml`, `src/` и две схемы из `docs/tasks/PS-001/api/`, указанные в Dockerfile. Добавить синтетический `default.env` с пустыми `DB_UNAME`, `DB_PASSWORD` и отключённым polling TryBit. Не копировать рабочие секреты. Проверенная команда:

   ```powershell
   docker build --progress=plain --iidfile target/ps004-docker-image.iid target/ps004-docker
   ```

Симуляция и созданные для проверки контейнеры остановлены. Живой Platega API, настоящие начисления и внешняя доставка вебхуков не проверены. Обязательные условия рабочего включения приведены в [описании провайдера](../api/providers/platega.md).

## Повторная проверка, раунд 2

11.12.2026, `PS-004`, основа и HEAD `5c8d25f95a0efe8865ba05a3c4cb300fed286f8b`. Команда Maven и конфигурация локальной симуляции из раздела «Воспроизведение». Отдельные копия и временный диск использованы для сохранения отчётов первого раунда. [Манифест 100 совпадающих входов](../../../../target/ps004-qa-round2/inputs.sha256).

| Проверка | Результат |
| --- | --- |
| Maven, JDK Corretto 25.0.4.1, Maven 3.9.16 | Код 0. 88 тестов, 87 прошли, ошибок и падений нет. Пропущен только боевой `TrybitLiveApiTest`. [Журнал Maven](../../../../target/ps004-qa-round2/maven-test.log) (стр. 301–304) |
| HTTP и конфигурация | 14 HTTP-сценариев Platega, 3 проверки проектов и 6 сценариев локальной симуляции Heleket/TryBit. Проверены отказ при общем секрете, регистрация до выдачи ссылки, длинная десятичная запись суммы и безопасный диагностический вывод. [XML Platega](../../../../target/ps004-qa-round2/work/target/surefire-reports/TEST-cs.youtrade.payment.platega.PlategaHttpContractTest.xml) · [XML проектов](../../../../target/ps004-qa-round2/work/target/surefire-reports/TEST-cs.youtrade.payment.trybit.PaymentProjectsTest.xml) · [XML прежних провайдеров](../../../../target/ps004-qa-round2/work/target/surefire-reports/TEST-cs.youtrade.payment.trybit.TrybitApiContractTest.xml) |
| Redis 7 | 4 сценария, все выполнены. Проверены несовпадающая и отсутствующая привязка, параллельные повторы, последовательность отмены и подтверждения, повтор после сбоя `XADD` под временным пользователем ACL без `DEL`. [XML Redis](../../../../target/ps004-qa-round2/work/target/surefire-reports/TEST-cs.youtrade.payment.platega.PlategaRedisIntegrationTest.xml) |
| Docker | Код 0. В образе прошли 77 из 87 тестов. Пропущены 4 Redis-сценария, 5 сценариев старой симуляции и 1 боевой тест. JAR запущен локально с фиктивными настройками. Проверены доступность Platega по проектам, явный отказ для TryBit и `503` при недоступной котировке. [XML Platega из образа](../../../../target/ps004-docker-round2-surefire/TEST-cs.youtrade.payment.platega.PlategaHttpContractTest.xml) · [Результат запуска](../../../../target/ps004-docker-round2-smoke.txt) |

## Повторная проверка, раунд 3

12.12.2026, ветка `PS-004`, HEAD и основа `5c8d25f95a0efe8865ba05a3c4cb300fed286f8b`. [Манифест SHA-256](../../../../target/ps004-qa-round3/inputs.sha256) связывает текущие файлы с копиями для Windows и Docker.

| Проверка | Результат |
| --- | --- |
| Maven, JDK Corretto 25.0.4.1, Maven 3.9.16 | Код 0, прошли 94 из 95 тестов. Пропущен боевой `TrybitLiveApiTest`. [Журнал Maven](../../../../target/ps004-qa-round3/maven-test.log) (стр. 317–324) |
| HTTP и схема | 19 HTTP-сценариев Platega, 6 сценариев симуляции Heleket/TryBit и 4 проверки JSON Schema прошли. Проверены ответы на вебхуки с отсутствующим или чужим контекстом, проверка котировки и ссылки в адаптере, диагностика HTTP DTO и ограничения `PLATEGA COMPLETED`. [XML Platega](../../../../target/ps004-qa-round3/work/target/surefire-reports/TEST-cs.youtrade.payment.platega.PlategaHttpContractTest.xml) · [XML Heleket/TryBit](../../../../target/ps004-qa-round3/work/target/surefire-reports/TEST-cs.youtrade.payment.trybit.TrybitApiContractTest.xml) · [XML схемы](../../../../target/ps004-qa-round3/work/target/surefire-reports/TEST-cs.youtrade.payment.finance.FinanceSchemaContractTest.xml) |
| Redis 7 | Получен `PONG` перед запуском, прошли все 6 сценариев. Проверены несовпадение контекста, истечение привязки, сохранение TTL при переходах, дубликатах и откате после сбоя `XADD` под ACL без `DEL`. [XML Redis](../../../../target/ps004-qa-round3/work/target/surefire-reports/TEST-cs.youtrade.payment.platega.PlategaRedisIntegrationTest.xml) |
| Docker | Код 0, прошли 82 из 94 тестов. Пропущены 6 Redis-сценариев, 5 сценариев старой симуляции и боевой тест. Проверка упакованного JAR с фиктивными настройками подтвердила запуск, обнаружение Platega в настроенном проекте, `400` для курсов TryBit и `503` при недоступной котировке Platega. [Результат запуска](../../../../target/ps004-docker-round3-smoke.txt) · [XML Platega из образа](../../../../target/ps004-docker-round3-surefire/TEST-cs.youtrade.payment.platega.PlategaHttpContractTest.xml) |

Maven запускался с временного диска `P:` с параметрами `-B -ntp -o -Dtrybit.live-check=false -Dplatega.test.redis.port=36547 -Dtrybit.test.base-url=http://127.0.0.1:36548/trybit/v2 test` и локальным Maven-кэшем. Команда Docker — `docker build --progress=plain --iidfile target/ps004-docker-round3-image.iid target/ps004-docker-round3`. Состав входов в `Dockerfile` проверен сборкой. Использовались изолированный Redis, Postman-симуляция и тестовый `default.env`. Рабочий кабинет, публичная доставка и реальные потребители Redis в этом прогоне не проверялись.

## Повторная проверка, раунд 4

12.12.2026, ветка `PS-004`, HEAD и основа `5c8d25f95a0efe8865ba05a3c4cb300fed286f8b`. Все 102 входа Maven совпадают между рабочей копией, тестовой копией Windows и Docker-контекстом. [Манифест SHA-256](../../../../target/ps004-qa-round4/inputs.sha256)

| Проверка | Результат |
| --- | --- |
| Maven, JDK Corretto 25.0.4.1, Maven 3.9.16 | Код 0, прошли 101 из 102 тестов. Пропущен боевой `TrybitLiveApiTest`. [Журнал Maven](../../../../target/ps004-qa-round4/maven-test.log) (стр. 335–342) |
| HTTP и схема | Прошли 25 HTTP-тестов Platega, 6 сценариев симуляции Heleket/TryBit и 5 проверок JSON Schema. Проверены неверные адреса с контролем отсутствия внешних запросов, передача исходного адреса с международным доменом, реквизиты вебхука и запрет `customerAmount` у `CANCELLED`. [XML Platega](../../../../target/ps004-qa-round4/work/target/surefire-reports/TEST-cs.youtrade.payment.platega.PlategaHttpContractTest.xml) · [XML Heleket/TryBit](../../../../target/ps004-qa-round4/work/target/surefire-reports/TEST-cs.youtrade.payment.trybit.TrybitApiContractTest.xml) · [XML схемы](../../../../target/ps004-qa-round4/work/target/surefire-reports/TEST-cs.youtrade.payment.finance.FinanceSchemaContractTest.xml) |
| Redis 7 | Перед прогоном получен `PONG`, прошли все 6 сценариев. [XML Redis](../../../../target/ps004-qa-round4/work/target/surefire-reports/TEST-cs.youtrade.payment.platega.PlategaRedisIntegrationTest.xml) |
| Docker | Сборка и запуск JAR завершились с кодом 0. При сборке прошли 89 из 101 теста. Пропущены 6 сценариев Redis, 5 сценариев симуляции прежних провайдеров и боевой тест. На запущенном JAR проверены `400` для неверного e-mail, `401` для вебхука без реквизитов и `200` для аутентифицированного уведомления вне платёжного сценария. [Результаты проверки JAR](../../../../target/ps004-docker-round4-smoke.txt) · [XML Platega из образа](../../../../target/ps004-docker-round4-surefire/TEST-cs.youtrade.payment.platega.PlategaHttpContractTest.xml) |

Maven запускался с временного диска `P:` и локальным кэшем. Параметры — `-B -ntp -o -Dtrybit.live-check=false -Dplatega.test.redis.port=36547 -Dtrybit.test.base-url=http://127.0.0.1:36548/trybit/v2 test`. Команда Docker — `docker build --progress=plain --iidfile target/ps004-docker-round4-image.iid target/ps004-docker-round4`. Redis и локальная симуляция остановлены. Проверки рабочего кабинета, публичной доставки и действующих читателей Redis в этом раунде не проводились.

`docker build --progress=plain --iidfile target/ps004-docker-round2-image.iid target/ps004-docker-round2` использовал синтетический `default.env` без рабочих секретов. В первом прогоне ограничение ACL проверилось, но вспомогательный вызов удаления пользователя попытался декодировать числовой ответ как строковый. Финальный прогон выполнен с корректным типом ответа.

Проверки с рабочим кабинетом Platega, реальной выдачей счетов и боевой доставкой вебхуков остаются за этапом подключения. Это повторная проверка разработчика.

## Повторная проверка, раунд 5

12.12.2026, ветка `PS-004`, HEAD и основа `5c8d25f95a0efe8865ba05a3c4cb300fed286f8b`. Сверены все 104 входа Maven в рабочем дереве, двух тестовых копиях Windows и Docker-контексте. [Манифест SHA-256](../../../../target/ps004-qa-round5/inputs.sha256)

| Проверка | Результат |
| --- | --- |
| Maven, JDK Corretto 25.0.4.1, Maven 3.9.16 | Код 0. Прошли 115 из 116 тестов, среди них 32 HTTP-сценария Platega, 7 сценариев Redis 7, 6 проверок слотов, проверки общей финансовой схемы и оба прежних провайдера в симуляции. Пропущен только боевой `TrybitLiveApiTest`. [Журнал Maven](../../../../target/ps004-qa-round5/maven-test.log) (стр. 358–365) · [HTTP XML](../../../../target/ps004-qa-round5/work/target/surefire-reports/TEST-cs.youtrade.payment.platega.PlategaHttpContractTest.xml) · [Redis XML](../../../../target/ps004-qa-round5/work/target/surefire-reports/TEST-cs.youtrade.payment.platega.PlategaRedisIntegrationTest.xml) |
| Redis Cluster | Одноузловый Redis 7 получил все 16384 слота и состояние `ok`. Прошли все 13 проверок, из них 7 с реальным Redis. Проверена независимая публикация в два потока с одинаковым тегом. Маршрутизация между несколькими узлами и перераспределение слотов не проверялись. [Состояние узла](../../../../target/ps004-qa-round5-cluster/cluster-info.txt) · [Журнал Maven](../../../../target/ps004-qa-round5-cluster/maven-test.log) (стр. 66–73) · [XML Redis Cluster](../../../../target/ps004-qa-round5-cluster/work/target/surefire-reports/TEST-cs.youtrade.payment.platega.PlategaRedisIntegrationTest.xml) |
| Docker | Сборка и запуск JAR завершились с кодом 0. При сборке прошли 102 из 115 тестов. Пропущены 7 сценариев Redis, 5 сценариев локальной симуляции и боевой TryBit. JAR вернул `400` для адреса с U+200B в домене, ожидаемые коды для запросов курсов и аутентификации вебхука. [Проверка JAR](../../../../target/ps004-docker-round5-smoke.txt) · [HTTP XML образа](../../../../target/ps004-docker-round5-surefire/TEST-cs.youtrade.payment.platega.PlategaHttpContractTest.xml) |

Полный прогон Maven выполнялся с диска `P:` и локального кэша с параметрами `-B -ntp -o -Dtrybit.live-check=false -Dplatega.test.redis.port=36547 -Dtrybit.test.base-url=http://127.0.0.1:36548/trybit/v2 test`. Для Redis Cluster использовался диск `R:`, порт `36550` и `-Dtest=PlategaRedisIntegrationTest,PlategaEventPublisherTest`. Образ собран командой `docker build --progress=plain --iidfile target/ps004-docker-round5-image.iid target/ps004-docker-round5`. Временные Redis и симуляция остановлены. Рабочий кабинет, публичная доставка и работающие потребители Redis остаются вне локальной проверки.

## Повторная проверка, раунд 6

12.12.2026, ветка `PS-004`, HEAD и основа `5c8d25f95a0efe8865ba05a3c4cb300fed286f8b`. Сверены 104 входа Maven в рабочем дереве, тестовой копии Windows и Docker-контексте. По сравнению с раундом 5 изменились проверка `buyerEmail` и HTTP-тесты адреса. [Манифест SHA-256](../../../../target/ps004-qa-round6/inputs.sha256) · [Список изменённых входов](../../../../target/ps004-qa-round6/changed-maven-inputs.txt)

| Проверка | Результат |
| --- | --- |
| Maven, JDK Corretto 25.0.4.1, Maven 3.9.16 | Код 0. Прошли 117 из 118 тестов, включая 34 HTTP-сценария Platega, 7 тестов на Redis 7 и все 6 сценариев Heleket/TryBit с симуляцией. Пропущен боевой `TrybitLiveApiTest`. [Журнал Maven](../../../../target/ps004-qa-round6/maven-test.log) (стр. 364–371) · [HTTP XML Platega](../../../../target/ps004-qa-round6/work/target/surefire-reports/TEST-cs.youtrade.payment.platega.PlategaHttpContractTest.xml) · [XML Redis](../../../../target/ps004-qa-round6/work/target/surefire-reports/TEST-cs.youtrade.payment.platega.PlategaRedisIntegrationTest.xml) |
| Docker | Сборка и проверка запуска JAR завершились с кодом 0. При сборке прошли 104 из 117 тестов. Пропущены 7 сценариев Redis, 5 сценариев локальной симуляции и боевой TryBit. Запущенный JAR вернул `400` для домена с U+200B и дошёл до запроса котировки для `col·legi.cat`, вернув ожидаемый `503` при недоступной тестовой котировке. [Проверка JAR](../../../../target/ps004-docker-round6-smoke.txt) · [HTTP XML образа](../../../../target/ps004-docker-round6-surefire/TEST-cs.youtrade.payment.platega.PlategaHttpContractTest.xml) |

Maven выполнялся с диска `P:` и локального кэша с параметрами `-B -ntp -o -Dtrybit.live-check=false -Dplatega.test.redis.port=36547 -Dtrybit.test.base-url=http://127.0.0.1:36548/trybit/v2 test`. Образ собран командой `docker build --progress=plain --iidfile target/ps004-docker-round6-image.iid target/ps004-docker-round6`. Временный Redis и симуляция остановлены. Проверку Redis Cluster из раунда 5 в этом раунде не повторяли. Рабочий кабинет и публичная доставка остаются вне локальной проверки.

## Повторная проверка, раунд 7

12.12.2026, ветка `PS-004`, HEAD и основа `5c8d25f95a0efe8865ba05a3c4cb300fed286f8b`. Сверены 104 входа Maven в рабочем дереве, тестовой копии Windows и Docker-контексте. По сравнению с раундом 6 изменились проверка адреса и HTTP-тесты. [Манифест SHA-256](../../../../target/ps004-qa-round7/inputs.sha256) · [Список изменённых входов](../../../../target/ps004-qa-round7/changed-maven-inputs.txt)

| Проверка | Результат |
| --- | --- |
| Maven, JDK Corretto 25.0.4.1, Maven 3.9.16 | Код 0. Прошли 122 из 123 тестов, включая все 39 HTTP-сценариев Platega, 7 сценариев на Redis 7 и 6 сценариев Heleket/TryBit с локальной симуляцией. Пропущен боевой `TrybitLiveApiTest`. [Журнал Maven](../../../../target/ps004-qa-round7/maven-test.log) (стр. 379–386) · [HTTP XML Platega](../../../../target/ps004-qa-round7/work/target/surefire-reports/TEST-cs.youtrade.payment.platega.PlategaHttpContractTest.xml) · [XML Redis](../../../../target/ps004-qa-round7/work/target/surefire-reports/TEST-cs.youtrade.payment.platega.PlategaRedisIntegrationTest.xml) |
| Docker | Сборка и проверка JAR завершились с кодом 0. При сборке прошли 109 из 122 тестов. Пропущены 7 сценариев Redis, 5 сценариев локальной симуляции и боевой TryBit. JAR вернул `400` для неверной средней точки и недекодируемой ACE-метки. Для корректного адреса с `col·legi.cat` получен ожидаемый `503` при недоступной тестовой котировке. [Проверка JAR](../../../../target/ps004-docker-round7-smoke.txt) · [HTTP XML образа](../../../../target/ps004-docker-round7-surefire/TEST-cs.youtrade.payment.platega.PlategaHttpContractTest.xml) |

Maven запущен с временного диска `P:` и локального кэша с параметрами `-B -ntp -o -Dtrybit.live-check=false -Dplatega.test.redis.port=36547 -Dtrybit.test.base-url=http://127.0.0.1:36548/trybit/v2 test`. Образ собран командой `docker build --progress=plain --iidfile target/ps004-docker-round7-image.iid target/ps004-docker-round7`. Временный Redis и симуляция остановлены. Redis Cluster, рабочий кабинет и публичная доставка в этом раунде не проверялись.

## Повторная проверка, раунд 8

12.12.2026, ветка `PS-004`, HEAD и основа `5c8d25f95a0efe8865ba05a3c4cb300fed286f8b`. Сверены 104 входа Maven в рабочем дереве, тестовой копии Windows и Docker-контексте. От раунда 7 отличаются POM, валидатор адреса и HTTP-тесты. [Манифест SHA-256](../../../../target/ps004-qa-round8/inputs.sha256) · [Список изменённых входов](../../../../target/ps004-qa-round8/changed-maven-inputs.txt)

| Проверка | Результат |
| --- | --- |
| Maven, JDK Corretto 25.0.4.1, Maven 3.9.16 | Код 0. Прошли 124 из 125 тестов, включая все 41 HTTP-сценарий Platega, 7 проверок на Redis 7 и 6 сценариев Heleket/TryBit с симуляцией. Пропущен боевой `TrybitLiveApiTest`. [Журнал Maven](../../../../target/ps004-qa-round8/maven-test.log) (стр. 385–392) · [HTTP XML Platega](../../../../target/ps004-qa-round8/work/target/surefire-reports/TEST-cs.youtrade.payment.platega.PlategaHttpContractTest.xml) · [XML Redis](../../../../target/ps004-qa-round8/work/target/surefire-reports/TEST-cs.youtrade.payment.platega.PlategaRedisIntegrationTest.xml) |
| Docker | Сборка и запуск JAR завершились с кодом 0. При сборке прошли 111 из 124 тестов. Пропущены 7 сценариев Redis, 5 сценариев локальной симуляции и боевой TryBit. На запущенном JAR обе формы `straße.de` прошли валидацию и получили `503` при недоступной тестовой котировке. Некорректная ACE-метка и неверная средняя точка получили `400`. [Проверка JAR](../../../../target/ps004-docker-round8-smoke.txt) · [HTTP XML образа](../../../../target/ps004-docker-round8-surefire/TEST-cs.youtrade.payment.platega.PlategaHttpContractTest.xml) |

Maven выполнялся с диска `P:` и локального кэша с параметрами `-B -ntp -o -Dtrybit.live-check=false -Dplatega.test.redis.port=36547 -Dtrybit.test.base-url=http://127.0.0.1:36548/trybit/v2 test`. Контекст Docker включал обновлённый POM на существующем шаге его копирования. Команда сборки — `docker build --progress=plain --iidfile target/ps004-docker-round8-image.iid target/ps004-docker-round8`. Временный Redis и симуляция остановлены. Redis Cluster, рабочий кабинет и публичная доставка остаются вне этого прогона.

## Повторная проверка, раунд 9

12.12.2026, ветка `PS-004`, HEAD и основа `5c8d25f95a0efe8865ba05a3c4cb300fed286f8b`. Сверены 104 входа Maven в рабочем дереве, тестовой копии Windows и Docker-контексте. От раунда 8 отличаются валидатор адреса и HTTP-тесты. [Манифест SHA-256](../../../../target/ps004-qa-round9/inputs.sha256) · [Список изменённых входов](../../../../target/ps004-qa-round9/changed-maven-inputs.txt)

| Проверка | Результат |
| --- | --- |
| Maven, JDK Corretto 25.0.4.1, Maven 3.9.16 | Код 0. Прошли 129 из 130 тестов, включая 46 HTTP-сценариев Platega, 7 тестов на Redis 7 и 6 сценариев Heleket/TryBit. Пропущен боевой `TrybitLiveApiTest`. HTTP-тесты подтвердили `400` для U+180F, U+E0100 и U+1806 до вызовов провайдера и приём адресов с допустимыми соединителями. [Журнал Maven](../../../../target/ps004-qa-round9/maven-test.log) (стр. 400–407) · [HTTP XML Platega](../../../../target/ps004-qa-round9/work/target/surefire-reports/TEST-cs.youtrade.payment.platega.PlategaHttpContractTest.xml) · [XML Redis](../../../../target/ps004-qa-round9/work/target/surefire-reports/TEST-cs.youtrade.payment.platega.PlategaRedisIntegrationTest.xml) |
| Docker | Сборка и проверка JAR завершились с кодом 0. При сборке прошли 116 из 129 тестов. Пропущены 7 тестов Redis, 5 сценариев симуляции и боевой TryBit. Запущенный JAR вернул `400` для U+180F и U+E0100. Обе формы `straße.de` прошли проверку адреса и вернули ожидаемый `503` при недоступной тестовой котировке. [Проверка JAR](../../../../target/ps004-docker-round9-smoke.txt) · [HTTP XML образа](../../../../target/ps004-docker-round9-surefire/TEST-cs.youtrade.payment.platega.PlategaHttpContractTest.xml) |

Maven запускался с временного диска `P:` и локального кэша с параметрами `-B -ntp -o -Dtrybit.live-check=false -Dplatega.test.redis.port=36547 -Dtrybit.test.base-url=http://127.0.0.1:36548/trybit/v2 test`. Команда Docker — `docker build --progress=plain --iidfile target/ps004-docker-round9-image.iid target/ps004-docker-round9`. Временный Redis и симуляция остановлены. Redis Cluster, рабочий кабинет и публичная доставка остались вне локального прогона.

## Повторная проверка, раунд 10

12.12.2026, ветка `PS-004`, основа и HEAD `5c8d25f95a0efe8865ba05a3c4cb300fed286f8b`. Все 104 входа Maven совпали с копиями для Windows и Docker. [Манифест](../../../../target/ps004-qa-round10/inputs.sha256) · [Изменения относительно раунда 9](../../../../target/ps004-qa-round10/changed-maven-inputs.txt)

- Maven с JDK Corretto 25.0.4.1, Redis 7 и Postman-симуляцией завершился с кодом 0. Прошёл 131 из 132 тестов, включая 48 HTTP-сценариев Platega, 7 сценариев Redis и 6 сценариев Heleket/TryBit. Пропущен боевой TryBit. Команда на временном диске `P:` использовала параметры `-B -ntp -o -Dtrybit.live-check=false -Dplatega.test.redis.port=36547 -Dtrybit.test.base-url=http://127.0.0.1:36548/trybit/v2 test` и локальный кэш Maven. [Журнал](../../../../target/ps004-qa-round10/maven-test.log) (стр. 406–413) · [HTTP XML](../../../../target/ps004-qa-round10/work/target/surefire-reports/TEST-cs.youtrade.payment.platega.PlategaHttpContractTest.xml)
- `docker build --progress=plain --iidfile target/ps004-docker-round10-image.iid target/ps004-docker-round10` и проверка JAR завершились с кодом 0. В образе прошли 118 из 131 теста. Пропущены 7 проверок Redis, 5 сценариев симуляции и боевой TryBit. Упакованный сервис вернул `400` для U+1806 в обеих формах. [HTTP XML образа](../../../../target/ps004-docker-round10-surefire/TEST-cs.youtrade.payment.platega.PlategaHttpContractTest.xml) · [Проверка JAR](../../../../target/ps004-docker-round10-smoke.txt)

Временные Redis и Postman-симуляция остановлены. Redis Cluster, рабочий кабинет и публичная доставка остаются вне этого прогона.

### Решение по QA для коммита PS-004

По решению пользователя QA для текущего коммита зачтён без дополнительного прогона. Замечание о длине Unicode-адреса отложено. Фактические результаты раунда 10 приведены выше. [Итог ревью](../implementation/review-10.md)
