# Исправления четвёртого ревью Platega

В рабочей ветке `PS-004` исправлены три замечания ревью на основе `5c8d25f95a0efe8865ba05a3c4cb300fed286f8b`. [Замечания](../implementation/review-4.md) · [Передача раунда 5](../implementation/summary-5.md).

- Ключ счёта и сконфигурированный поток попадают в один слот Redis. Полное имя потока в ключе отделяет счета потоков с одним тегом. Для тестовых счетов старой сборки на потоке с тегом прежняя запись не находится по новому ключу, и вебхук получает `503`. [Построение ключа и обработка отсутствующей записи](../../../../src/main/java/cs/youtrade/payment/service/platega/PlategaEventPublisher.java) (стр. 89–130).
- Домен проверяется в исходном адресе. Скрытые символы, которые IDN-преобразование удаляет, приводят к `400` до внешних запросов. Принятый международный адрес передаётся Platega в исходном виде. [Валидация](../../../../src/main/java/cs/youtrade/payment/service/platega/PlategaPaymentService.java) (стр. 146–169) · [Регрессии](../../../../src/test/java/cs/youtrade/payment/platega/PlategaHttpContractTest.java) (стр. 189–206).
- Низкоуровневый разбор полей общий. Ограничения котировки определяет адаптер Platega, ограничения сумм выгрузок применяет сверка. [Разбор полей](../../../../src/main/java/cs/youtrade/payment/util/gson/JsonFields.java) · [Адаптер Platega](../../../../src/main/java/cs/youtrade/payment/util/platega/PlategaCommunicationEndpoint.java) (стр. 82–112) · [Сверка](../../../../src/main/java/cs/youtrade/payment/finance/provider/FinanceFields.java) (стр. 56–63).

Прошли 115 из 116 тестов Maven. Пропущен боевой TryBit. На одноузловом Redis Cluster прошли все 13 проверок. Docker-сборка и проверка JAR завершились успешно. [Отчёт раунда 5](../testing/results.md) (раздел «Повторная проверка, раунд 5»).

Рабочий кабинет и маршрутизация Redis Cluster между несколькими узлами остаются непроверенными. [Передача](../implementation/summary-5.md) (раздел «Проверки и передача»).
