# PS-004 — сводка разработки, раунд 8

Ветка `PS-004`, основа и HEAD `5c8d25f95a0efe8865ba05a3c4cb300fed286f8b`. Исправлено замечание о разных результатах для `straße.de` и его Punycode-представления из [ревью седьмого раунда](review-7.md).

По согласованию с пользователем добавлена зависимость `com.ibm.icu:icu4j:78.3`. Сервис обрабатывает обе формы через UTS #46 в непереходном режиме. ICU выполняет проверки STD3, BiDi, CONTEXTJ и CONTEXTO. Результат ASCII-преобразования служит для проверки домена и длины. В запрос выставления счёта передаётся исходный адрес. [Зависимость](../../../../pom.xml) (стр. 67–72) · [Конфигурация и проверка](../../../../src/main/java/cs/youtrade/payment/service/platega/PlategaPaymentService.java) (стр. 32–38, 148–170) · [Адаптер](../../../../src/main/java/cs/youtrade/payment/util/platega/PlategaCommunicationEndpoint.java) (передача `metadata.user_email`) · [Контракт](../api/changes.md) (стр. 37).

HTTP-регрессии проверяют успешную выдачу счёта для `fixture@straße.de` и `fixture@xn--strae-oqa.de` с сохранением исходного e-mail. Неверная средняя точка в Unicode и ACE и недействительная метка `xn--a` отклоняются до внешних вызовов. [HTTP-тесты](../../../../src/test/java/cs/youtrade/payment/platega/PlategaHttpContractTest.java) (стр. 189–211).

## Проверки и передача

Команды и результаты приведены в [отчёте раунда 8](../testing/results.md). [Список путей](../../../../target/ps004-qa-round8/handoff-status.txt) включает файлы из `git ls-files --others --exclude-standard`. Отслеживаемый [diff](../../../../target/ps004-qa-round8/tracked.diff) соответствует `git diff 5c8d25f95a0efe8865ba05a3c4cb300fed286f8b`. [SHA-256 входов сборки и тестов](../../../../target/ps004-qa-round8/inputs.sha256).

Рабочий кабинет остаётся непроверенным. Снимок подготовлен для независимого ревью и QA. [Условия подключения](../api/providers/platega.md) (стр. 15–21).
