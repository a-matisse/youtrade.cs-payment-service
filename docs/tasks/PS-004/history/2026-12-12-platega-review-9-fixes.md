# Исправление девятого ревью Platega

В `PS-004` запрет U+1806 применяется к декодированному домену после IDNA-проверки. Исходный домен проходит проверку на удаляемые символы до нормализации. Unicode `ᠠ᠆ᠡ.example` и его Punycode-форма `xn--c6e5ce.example` теперь одинаково получают `400` до запроса котировки или создания счёта. [Ревью](../implementation/review-9.md) · [Валидатор](../../../../src/main/java/cs/youtrade/payment/service/platega/PlategaPaymentService.java) (стр. 160–173) · [HTTP-регрессия](../../../../src/test/java/cs/youtrade/payment/platega/PlategaHttpContractTest.java) (стр. 201–213).

Прошёл 131 из 132 тестов Maven. Боевой TryBit пропущен. Docker-сборка и проверка JAR прошли. Рабочий кабинет остаётся непроверенным. [Отчёт](../testing/results.md) (раздел «Повторная проверка, раунд 10») · [Передача](../implementation/summary-10.md).
