# PS-008 · передача раунда 1

27.12.2026 · Standard · ветка PS-008, основа main и HEAD `a9b3beefbb2c4d72c41641832ad997a432c62af7`. Состав — `git diff HEAD` и все файлы `git ls-files --others --exclude-standard` под src и docs/tasks/PS-008. [Поручение](../../../external-patches/1/proposal.md) уже было в индексе и осталось без изменений со стороны разработчика.

[План и критерии](../architecture/plan.md) · [Изменения API](../api/changes.md) · [Матрица](../api/providers.md). Потребители хранят распределение, отдельно подтверждают выписки и начальные остатки. Шлюз не управляет средствами и не хранит историю. Повторно использованы PS-001, MoneyMath, клиенты и платёжные преобразования. Проверять границы проекта и доступ к кошельку отдельно от успешности запроса. Вне проекта изменений нет.

## Версия и проверки разработчика

Хеш версии `B0C6CFBD45E427F670B1557835912EB1F06C4C64DA6B187848689DED085EAD1C`. SHA-256 от UTF-8 строк `путь SHA256` с LF между строками, сортировка PowerShell Sort-Object по путям от корня, хеши в верхнем регистре. Включены 41 изменённый или новый файл под src, Dockerfile и OpenAPI PS-008. Содержимое сверено с копией qa2.

- Первый прогон qa1 обнаружил числовой формат даты в автономном MVC и нарушение типа исключения при исчерпании пула. Зафиксированы ISO и совместимый HTTP 502 клиентского слоя. Повторено 20 проверок без ошибок в targeted. См. [проверку дат](../../../../src/test/java/cs/youtrade/payment/finance/FinanceGatewayHttpTest.java) и [проверку пула](../../../../src/test/java/cs/youtrade/payment/finance/FinanceProviderHttpTest.java).
- Docker, JDK 25, `mvn -o -B -ntp -Dtrybit.test.base-url=http://127.0.0.1:18450/trybit/v2 -Dtrybit.live-check=false -Ddmpay.test.redis.port=6379 -Dplatega.test.redis.port=6379 test`. Redis 7 с PONG и Postman CLI simulation run для trybit.sim.yaml на loopback общей изолированной сети. Код 0, 204 теста, 0 ошибок, 0 падений, пропущен один боевой TrybitLiveApiTest. Включены 11 новых проверок с валидацией OpenAPI и 6 TrybitApiContractTest. Локальные доказательства — `target/ps008/qa2.log` и `target/ps008/qa2/target/surefire-reports/TEST-*.xml`. Временные сервисы остановлены и удалены.
- `docker build --progress=plain -t payment-ps008:qa target/ps008/build1` с синтетическим default.env, код 0. Отдельный встроенный профиль без Postman и Redis, 190 тестов, пропущено 34, падений нет. Журнал `target/ps008/build1.log`. Ни один прогон не использовал рабочие секреты или реальные операции.
- Проверены git diff --check от основы и новые файлы через --no-index. Перед коммитом требуется одобрение актуального результата после независимого QA.
