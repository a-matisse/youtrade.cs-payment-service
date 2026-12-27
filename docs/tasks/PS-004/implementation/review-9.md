# PS-004 — независимое ревью, раунд 9

**Требуется исправление.** Разработчику ветки `PS-004` поручено реализовать единый профиль проверки домена `buyerEmail` для Unicode и Punycode, покрыть его общей матрицей HTTP-регрессий и передать результат на ревью и QA.

## Проверенная версия

Ветка PS-004, основа и HEAD `5c8d25f95a0efe8865ba05a3c4cb300fed286f8b`. Совпали [diff относительно основы](../../../../target/ps004-review9/tracked.diff), 23 отслеживаемых и [63 новых пути](../../../../target/ps004-review9/untracked.txt) из [передачи](summary-9.md). Все 104 файла из [манифеста SHA-256](../../../../target/ps004-qa-round9/inputs.sha256) совпали с рабочим деревом и независимой тестовой копией. От раунда 8 среди этих входов изменились только валидатор адреса и HTTP-тесты Platega. [Сверка diff и путей](../../../../target/ps004-review9/path-check.txt) (стр. 1–4) · [Сверка входов](../../../../target/ps004-review9/input-check.txt) (стр. 1) · [Изменённые входы](../../../../target/ps004-qa-round9/changed-maven-inputs.txt) (стр. 1–2).

## Замечание

**[P3] Применяйте единый профиль к Unicode и Punycode.** ICU принимает обе формы домена `ᠠ᠆ᠡ.example`. Валидатор ищет U+1806 только в исходной строке, поэтому Unicode-форма получает `400` без вызовов Platega, а `xn--c6e5ce.example` доходит до запроса котировки и создания счёта. [Валидатор](../../../../src/main/java/cs/youtrade/payment/service/platega/PlategaPaymentService.java) (стр. 160–170) · [Контракт](../api/changes.md) (стр. 37) · [Правило проекта](../../../agent-instructions/project/payments.md) · [Проба раунда 9](../../../../target/ps004-review9/email-probe-retry.log) (стр. 21, 25) · [Результаты раунда 7](../../../../target/ps004-review9/email-probe-comparison-7.log) и [раунда 8](../../../../target/ps004-review9/email-probe-comparison-8.log) (в обоих журналах стр. 22, 26).

## Поручение разработчику

1. До преобразования отклоняйте исходный домен, если он содержит кодовые точки со статусом `ignored` в UTS #46. Platega получает исходный адрес, поэтому эту проверку нужно выполнить до того, как ICU удалит такие символы. [Таблица UTS #46](https://www.unicode.org/reports/tr46/#IDNA_Mapping_Table)
2. Приводите обе формы домена к нормализованным Unicode-меткам через ICU4J в непереходном режиме. Используйте проверки ICU для структуры, контекста и двунаправленного текста, а допустимость кодовых точек нормализованных меток проверяйте по таблице IDNA2008 для той же версии Unicode. Замените специальный запрет U+1806 проверкой по таблице. Проверяйте длину домена по ASCII-представлению. [Данные IDNA2008](https://www.unicode.org/reports/tr46/#IDNA_Derived_Property) · [API ICU4J](https://unicode-org.github.io/icu-docs/apidoc/released/icu4j/com/ibm/icu/text/IDNA.html)
3. Зафиксируйте этот профиль в контракте `buyerEmail` и передавайте Platega исходный адрес после успешной проверки. [Контракт](../api/changes.md) (стр. 37)

Соберите случаи предыдущих раундов в одну параметризованную матрицу HTTP-регрессий. [Текущие HTTP-тесты](../../../../src/test/java/cs/youtrade/payment/platega/PlategaHttpContractTest.java) (стр. 189–212)

- Обе формы `straße.de` и `col·legi.cat`, а также домены с допустимыми контекстными соединителями проходят проверку. Фикстура Platega получает исходный адрес.
- Обе формы доменов с U+1806 и с неверным контекстом средней точки, некорректная метка `xn--a`, домен с пустой меткой и исходные домены с удаляемыми символами дают `400`. Фикстура не получает вызовов котировки или создания счёта.

## Проверки и ограничения

- `git diff --check` от основы и `git diff --no-index --check -- NUL` по 63 новым файлам не выявили пробельных ошибок. [Журнал](../../../../target/ps004-review9/diff-check.log) (стр. 1–64).
- Независимый `mvn -B -ntp -o -Dtrybit.live-check=false test` на JDK 25 с локальным кэшем через временный диск Q: — 116 из 129, без падений и ошибок. Прошли все 46 HTTP-сценариев Platega. Пропущены 7 сценариев настоящего Redis, 5 сценариев симуляции и боевой TryBit. Отдельный прогон `mvn -B -ntp -o -Dtrybit.live-check=false -Dtrybit.test.base-url=http://127.0.0.1:57146/trybit/v2 -Dtest=TrybitApiContractTest surefire:test` с локальной Postman-симуляцией прошёл все 6 сценариев Heleket/TryBit. [Журнал Maven](../../../../target/ps004-review9/maven-test.log) (стр. 229–237, 255, 378–385) · [Журнал симуляции](../../../../target/ps004-review9/maven-simulation.log) (стр. 50–61) · [Коды выхода](../../../../target/ps004-review9/commands.txt) (стр. 1, 4–6).
- Замечание раунда 8 устранено: исходные домены с U+180F и U+E0100 дают `400` до котировки и создания счёта. Контекстно допустимые соединители покрыты прошедшими HTTP-тестами. [Проба](../../../../target/ps004-review9/email-probe-retry.log) (стр. 57, 61) · [HTTP-тесты](../../../../src/test/java/cs/youtrade/payment/platega/PlategaHttpContractTest.java) (стр. 189–212) · [XML](../../../../target/ps004-review9/work/target/surefire-reports/TEST-cs.youtrade.payment.platega.PlategaHttpContractTest.xml) (стр. 2).
- Docker Engine недоступен; Docker-сборка и тесты на настоящем Redis независимо не повторялись. Сверены [диагностика Docker](../../../../target/ps004-review9/docker-version.log) (стр. 10), [XML Redis разработчика](../../../../target/ps004-qa-round9/work/target/surefire-reports/TEST-cs.youtrade.payment.platega.PlategaRedisIntegrationTest.xml) (стр. 2, 7 из 7) и [проверка JAR разработчика](../../../../target/ps004-docker-round9-smoke.txt) (стр. 1–12). Рабочий кабинет, публичная доставка и действующие потребители не проверялись. [Порядок включения](../api/changes.md) (раздел «Порядок включения Platega»).
