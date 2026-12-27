# Platega — разбор замечания о Punycode

В ветке `PS-004` подтверждена регрессия из раунда 7. `straße.de` проходит проверку, а эквивалентный `xn--strae-oqa.de` получает `400`: `java.net.IDN` выполняет обратную проверку по IDNA2003 и преобразует `ß` в `ss`. [Ревью](../implementation/review-7.md) (раздел «Замечание») · [Валидатор](../../../../src/main/java/cs/youtrade/payment/service/platega/PlategaPaymentService.java) (стр. 159–184) · [API JDK](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/net/IDN.html).

Изолированная Java-проба с `com.ibm.icu:icu4j:78.3` приняла обе формы `straße.de` и `col·legi.cat`. Варианты `col·egi.cat` в Unicode и Punycode получили ошибку контекста, а `xn--a.example` — ошибку ACE-метки. Проверена обработка UTS #46 без переходного режима с контекстными правилами. [Исходник пробы](../../../../target/Ps004IdnaReview7Probe.java) · [Результат, код 0](../../../../target/ps004-review7-icu-probe.log) · [API ICU](https://unicode-org.github.io/icu-docs/apidoc/released/icu4j/com/ibm/icu/text/IDNA.html).

Пользователь согласовал ICU4J 78.3. Обе формы домена теперь проверяются по UTS #46 в одном непереходном профиле. HTTP-регрессии подтвердили, что Platega получает исходный адрес, а неверная средняя точка и недействительная ACE-метка дают `400` до внешних вызовов. [Передача раунда 8](../implementation/summary-8.md) · [HTTP-регрессии](../../../../src/test/java/cs/youtrade/payment/platega/PlategaHttpContractTest.java) (стр. 189–211).

Прошли 124 из 125 тестов Maven. Боевой TryBit пропущен. Docker-сборка и проверка упакованного JAR успешно завершились. Поведение рабочего кабинета остаётся непроверенным. [Отчёт](../testing/results.md) (раздел «Повторная проверка, раунд 8»).
