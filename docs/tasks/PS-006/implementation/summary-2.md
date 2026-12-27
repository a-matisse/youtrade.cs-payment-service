# PS-006 · MoneyMath · Раунд 2

Ветка PS-006, база main и HEAD 90aab1fe881d7d7f81e503a84cedc83cf431025b. Состав передачи — git diff от базы и все файлы git ls-files --others --exclude-standard. К [первой передаче](summary-1.md) добавлены [ревью](review-1.md) и эта сводка. Вне репозитория изменений нет.

## Исправления R1–R3

- R1. Мапперы истории заменяли выходящие за допустимую точность числа отсутствующими значениями. Перед подготовкой платёжного события [FinanceFields](../../../../src/main/java/cs/youtrade/payment/finance/provider/FinanceFields.java) (стр. 55–66) проверяет исходные поля, выбранные в [Heleket](../../../../src/main/java/cs/youtrade/payment/finance/provider/HeleketFinanceMapper.java) (стр. 23–34) и [Trybit](../../../../src/main/java/cs/youtrade/payment/finance/provider/TrybitFinanceMapper.java) (стр. 23–32). [Регрессии публикации](../../../../src/test/java/cs/youtrade/payment/trybit/TrybitPaymentTest.java) (стр. 90–114) проверяют отказ и отсутствие записи в Redis.
- R2. Лишние нули дробных центов уменьшали допуск. [Шаг сверки](../../../../src/main/java/cs/youtrade/payment/service/dmpay/DmpayRates.java) (стр. 58–72) теперь ограничен масштабом учёта. См. [контракт](../api/changes.md) (раздел «Точность поступления»).
- R3. Раньше проверка предела V2 предшествовала чтению версии. [Выбор версии](../../../../src/main/java/cs/youtrade/payment/service/dmpay/DmpayPaymentService.java) (стр. 111–119) теперь предшествует проверке оценки при создании, webhook и refresh. [Регрессии DMpay](../../../../src/test/java/cs/youtrade/payment/dmpay/DmpayContractTest.java) (стр. 218–263) включают повторное зачисление с дописанным нулём и различие старого и нового счёта при 1E20 USD.

## Проверка версии

[До исправлений](../../../../target/ps006red/qa.log) (стр. 287–294) упали 6 из 9 новых сценариев. После исправлений повторена [команда первого раунда](summary-1.md) (раздел «Проверки разработчика») с локальными Redis и Postman. Все 125 файлов src совпали по SHA-256 с [копией прогона](../../../../target/ps006r2/work/src/). Код 0, [журнал](../../../../target/ps006r2/qa.log) (стр. 547–550) и [16 XML](../../../../target/ps006r2/work/target/surefire-reports/) подтверждают 185 успешных, 0 ошибок, 0 падений, единственный пропуск TrybitLiveApiTest. Включены 32 сценария DmpayContractTest, 7 PlategaRedisIntegrationTest, 6 TrybitApiContractTest.

Выпуск отложен до [подтверждения потребителей](../api/changes.md) (раздел «Поручение потребителям до выпуска PS-006»). Фактическая выдача DMpay дробных центов и предельных старых счетов на боевом API не проверялась.
