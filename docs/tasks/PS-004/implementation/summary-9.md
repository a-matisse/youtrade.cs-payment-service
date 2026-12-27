# PS-004 — сводка разработки, раунд 9

Ветка `PS-004`, основа и HEAD `5c8d25f95a0efe8865ba05a3c4cb300fed286f8b`. Исправлена регрессия проверки исходного домена из [ревью раунда 8](review-8.md).

Перед вызовом `nameToASCII` сервис проверяет каждую кодовую точку исходного домена по данным нормализации UTS #46 из ICU4J. Пустое отображение означает, что символ исчезнет при преобразовании, поэтому адрес отклоняется. U+1806 получает отдельный отказ по прежнему правилу. Соединители U+200C и U+200D остаются на контекстной проверке ICU. [Валидатор](../../../../src/main/java/cs/youtrade/payment/service/platega/PlategaPaymentService.java) (стр. 33–36, 160–170) · [Локальная проба ICU](../../../../target/ps004-review8-normalizer-probe.log) (стр. 1–10) · [Источник данных ICU4J 78.3](https://raw.githubusercontent.com/unicode-org/icu/release-78.3/icu4j/main/core/src/main/java/com/ibm/icu/impl/UTS46.java).

HTTP-регрессии проверяют `400` до внешних вызовов для U+180F, U+E0100 и U+1806. Допустимые домены с обоими соединителями проходят и передаются фикстуре в исходном виде. Регрессии для Unicode- и ACE-форм из предыдущих раундов входят в тот же прогон. [HTTP-тесты](../../../../src/test/java/cs/youtrade/payment/platega/PlategaHttpContractTest.java) (стр. 189–212) · [Контракт](../api/changes.md) (стр. 37).

## Проверки и передача

Команды, результаты и пропуски приведены в [отчёте разработчика](../testing/results.md) в разделе «Повторная проверка, раунд 9». [Список путей](../../../../target/ps004-qa-round9/handoff-status.txt) включает файлы из `git ls-files --others --exclude-standard`. Отслеживаемый [diff](../../../../target/ps004-qa-round9/tracked.diff) соответствует `git diff 5c8d25f95a0efe8865ba05a3c4cb300fed286f8b`. [SHA-256 входов сборки и тестов](../../../../target/ps004-qa-round9/inputs.sha256).

Снимок подготовлен для независимого ревью и QA. Рабочий кабинет остаётся непроверенным. [Условия подключения](../api/providers/platega.md) (стр. 15–21).
