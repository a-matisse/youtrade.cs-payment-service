# PS-006 · Единая финансовая математика · Раунд 1

База main 90aab1fe881d7d7f81e503a84cedc83cf431025b. Для ревью и QA использовать git diff от этой базы и git ls-files --others --exclude-standard. Вне индекса находятся четыре документа PS-006 (этот итог, [план](../architecture/plan.md), [контракт](../api/changes.md), [учёт](../token-usage/usage.md)), четыре класса в util/finance и два теста, перечисленные ниже.

## Итог

- [MoneyMath](../../../../src/main/java/cs/youtrade/payment/util/finance/MoneyMath.java) (стр. 11–67) задаёт NUMERIC(40,20), деление с 40 знаками и HALF_EVEN, проверку без потерь и форматирование. [Правила проекта](../../../reference/financial-precision.md) (раздел «Финансовая математика») закрепляют эту политику. [ProviderDecimal](../../../../src/main/java/cs/youtrade/payment/util/finance/ProviderDecimal.java) (стр. 10–16) ограничивает внешние данные. [PaymentAmounts](../../../../src/main/java/cs/youtrade/payment/util/finance/PaymentAmounts.java) (стр. 12–21) проверяет суммы событий Trybit и Heleket.
- Старый расчёт DMpay отклонял дробные центы, фикстура моделировала только центы. [Сверка](../../../../src/main/java/cs/youtrade/payment/service/dmpay/DmpayRates.java) (стр. 48–72) учитывает шаг выплаты. [Регрессия](../../../../src/test/java/cs/youtrade/payment/dmpay/DmpayContractTest.java) (стр. 196–254) покрывает старую Redis-привязку, повторный credited, ошибку на последнем знаке и совпадение HTTP с Redis.
- [CalculationVersion](../../../../src/main/java/cs/youtrade/payment/util/finance/CalculationVersion.java) (стр. 3–6) отмечает новые счета V2. При отсутствии версии сохраняются [DMpay](../../../../src/main/java/cs/youtrade/payment/service/dmpay/DmpayBinding.java) (стр. 47–62) и [Platega](../../../../src/main/java/cs/youtrade/payment/util/platega/dto/PlategaInvoiceContext.java) (стр. 10–15) с прежними расчётами.

## Проверки разработчика

23.12.2026, JDK 25, Maven offline из копии рабочего дерева. SHA-256 всех 125 файлов src совпали с [копией](../../../../target/ps006d/work/src/). Postman simulation run postman/simulations/trybit.sim.yaml --port 18450 --no-history --output ndjson и Redis 7 на 127.0.0.1 после PONG. Команда mvn -o -B -ntp -Dtrybit.live-check=false -Dtrybit.test.base-url=http://127.0.0.1:18450/trybit/v2 -Dplatega.test.redis.port=55558 -Ddmpay.test.redis.port=55558 test завершилась с кодом 0.

[16 XML Surefire](../../../../target/ps006d/work/target/surefire-reports/) и [журнал](../../../../target/ps006d/qa.log) (Results) — 176 успешных, без ошибок и падений, пропущен только TrybitLiveApiTest. Новые [MoneyMathTest](../../../../src/test/java/cs/youtrade/payment/util/finance/MoneyMathTest.java) (стр. 13–44) и [DmpayRatesTest](../../../../src/test/java/cs/youtrade/payment/service/dmpay/DmpayRatesTest.java) (стр. 10–14) проверяют округление и переполнение. [Проверки Platega](../../../../src/test/java/cs/youtrade/payment/platega/PlategaHttpContractTest.java) (стр. 281–317) покрывают границу округления, отказ до создания и старый контекст.

## Ограничения

Выпуск отложен до независимого ревью, QA и подтверждения [потребителей](../api/changes.md) (раздел «Поручение потребителям до выпуска PS-006»). В локальном Steam Top-Up DmpayQuote ограничивает курс 18 знаками, PaymentNotice и PaymentEventPayload ограничивают суммы 12. В локальном lis-tm в TopUpType отсутствует PLATEGA. Внешние проекты не менялись. Реальная точность выплаты DMpay сверх центов не подтверждена.
