# PS-004 — сводка разработки, раунд 7

Ветка `PS-004`, основа и HEAD `5c8d25f95a0efe8865ba05a3c4cb300fed286f8b`. Исправлены оба случая из [ревью шестого раунда](review-6.md).

После синтаксической проверки домена через JDK сервис проверяет каждую ACE-метку `xn--`. Если `IDN.toUnicode` возвращает исходную метку, проверка отклоняет адрес. Для полученной Unicode-метки применяется контекстное правило средней точки между двумя `l`. Проверка одинакова для адресов, переданных в Unicode и Punycode. [Проверка меток](../../../../src/main/java/cs/youtrade/payment/service/platega/PlategaPaymentService.java) (стр. 166–184) · [Контракт](../api/changes.md) (стр. 37) · [JDK `toUnicode`](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/net/IDN.html#toUnicode(java.lang.String,int)) · [Правило средней точки](https://www.rfc-editor.org/rfc/rfc5892#appendix-A.3).

HTTP-регрессии проверяют `400` для `col·egi.cat`, его Punycode-представления и `xn--a.example` до запроса котировки и выставления счёта. Корректные `col·legi.cat`, `bücher.example` и их Punycode-представления передаются провайдеру в исходном виде. [HTTP-тесты](../../../../src/test/java/cs/youtrade/payment/platega/PlategaHttpContractTest.java) (стр. 189–210).

## Проверки и передача

Команды, результаты и пропуски перечислены в [отчёте раунда 7](../testing/results.md). [Список путей](../../../../target/ps004-qa-round7/handoff-status.txt) включает файлы из `git ls-files --others --exclude-standard`. Отслеживаемый [diff](../../../../target/ps004-qa-round7/tracked.diff) соответствует `git diff 5c8d25f95a0efe8865ba05a3c4cb300fed286f8b`. [SHA-256 входов сборки и тестов](../../../../target/ps004-qa-round7/inputs.sha256).

Рабочий кабинет остаётся непроверенным. Снимок подготовлен для независимого ревью и QA. [Условия подключения](../api/providers/platega.md) (стр. 15–21).
