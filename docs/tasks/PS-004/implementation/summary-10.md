# PS-004 — сводка разработки, раунд 10

Ветка `PS-004`, основа и HEAD `5c8d25f95a0efe8865ba05a3c4cb300fed286f8b`. Исправлена асимметрия Unicode и Punycode из [ревью раунда 9](review-9.md).

До преобразования сервис проверяет исходный домен на символы, удаляемые UTS #46. После проверки ASCII-формы сервис декодирует домен через ICU4J и применяет запрет U+1806 к результату. Парная HTTP-регрессия проверяет `400` и отсутствие вызовов котировки и создания счёта для `ᠠ᠆ᠡ.example` и `xn--c6e5ce.example`. [Валидатор](../../../../src/main/java/cs/youtrade/payment/service/platega/PlategaPaymentService.java) (стр. 160–173) · [HTTP-тесты](../../../../src/test/java/cs/youtrade/payment/platega/PlategaHttpContractTest.java) (стр. 201–213) · [Контракт](../api/changes.md) · [API ICU4J](https://unicode-org.github.io/icu-docs/apidoc/released/icu4j/com/ibm/icu/text/IDNA.html).

[Отчёт о проверках](../testing/results.md) (раздел «Повторная проверка, раунд 10») · [Список отслеживаемых и новых файлов](../../../../target/ps004-qa-round10/handoff-status.txt) · [Diff от основы](../../../../target/ps004-qa-round10/tracked.diff) · [SHA-256 входов Maven](../../../../target/ps004-qa-round10/inputs.sha256).

Снимок готов к независимому ревью и QA. Рабочий кабинет остаётся непроверенным. [Условия подключения](../api/providers/platega.md) (стр. 15–21).
