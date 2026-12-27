# Перенос регламента · раунд 1

`main`, основа `49c06d2187b0db7072f69ae294a6c2c21ff3d2d6`. Проверить `git diff --no-renames` от основы вместе с `git ls-files --others --exclude-standard`. Версия включает [план](../architecture/plan.md). SHA-256 перечня 243 путей — `9d7272fc0a3ef7f9840968fdc4ca986fea23d2d107920b8c94771d62a4c86138`. Сортировка по пути, строка «путь пробел SHA-256 байтов в нижнем регистре либо DELETED», UTF-8, LF в конце каждой строки. В каталоге текущей задачи учтён лишь план. Остальные материалы передачи создаются после снимка.

## Сверка принципов

| Область | Статус и решение |
| --- | --- |
| Полномочия, режимы, возобновление и завершение | Перенесены в [корень](../../../../../AGENTS.md) и [процесс](../../../../agent-instructions/workflow/development.md). Выбор по [риску](../../../../agent-instructions/workflow/classification.md), подтверждение итога Standard после QA. |
| Ветки, передача, Git | Объединены [роли](../../../../agent-instructions/workflow/roles.md) и [Git](../../../../agent-instructions/operations/git.md). Сохранены PS, план до реализации и отдельное явное поручение на слияние или выкладку. |
| Рабочая область и тесты | Адаптированы [изоляция](../../../../agent-instructions/operations/workspace.md) и [профиль QA](../../../../agent-instructions/operations/local-qa.md). Конфликт Docker-only разрешён в пользу штатной возможности запуска Windows. Сохранены JDK 25, Maven, Postman, Redis, subst, проверка Dockerfile и запрет реального счёта без поручения. |
| Модули, Spring, Lombok, JPA, очереди | Уже действовали. [Каталог](../../../../agent-instructions/README.md) связывает архитектуру, стиль, БД и проверки. Для [расчётов](../../../../reference/financial-precision.md) сохранён MoneyMath. |
| Сценарии, библиотека и адаптеры | Адаптированы к [проектам оплаты, HTTP и Redis](../../../../agent-instructions/project/payments.md). Неприменимы меню Telegram, оферта, ценообразование продаж, конкретные профили PostgreSQL и скрипты другого приложения. В [сборке](../../../../../pom.xml) этих модулей нет. |
| Документы и планы | Перенесены [соглашения](../../../../agent-instructions/documentation/conventions.md), [планирование](../../../../agent-instructions/documentation/planning.md), шаблоны карты и списка идей. По поручению старые пути заменены [категориями](../../../../README.md). История раундов сохранена. |

## Проверяемые изменения

Из 110 исходных файлов docs каталог обновлён, остальные 109 перенесены. Учёт main разделён по датам. Два документа DMpay, ранее вне индекса, входят в [работу 26 декабря](../../2026-12-26-dmpay/result.md). Для PS-006 и PS-007 итог извлечён из существующих отчётов. Исправлены ссылки на перенесённые Java-классы и требования потребителя.

Схемы совпали с основой по Git blob. Поменялись только пути в [Dockerfile](../../../../../Dockerfile) (строка 10), [финансовом тесте](../../../../../src/test/java/cs/youtrade/payment/finance/FinanceSchemaContractTest.java) (строка 19) и [DMpay](../../../../../src/test/java/cs/youtrade/payment/dmpay/DmpayContractTest.java) (строка 327). Сверены 129 файлов изолированного контекста. Docker build прошёл. Повторный `mvn test` в собранном образе с Redis дал 186 успешных проверок и 6 пропусков. Изменённые классы прошли полностью. Локальные материалы проверки находятся в `target/agents-port-1227/`, включая `build.log`, `mvn.log`, `mvn/surefire-reports/` и `moves.json`.
