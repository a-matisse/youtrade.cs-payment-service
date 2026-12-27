# PS-001 · Исправления по review-2

Исправлены оба замечания второго раунда. Изменения в рабочем дереве `PS-001`, без коммита. [Независимое ревью](../implementation/review-2.md) (раздел «Замечания») · [Передача третьего раунда](../implementation/summary-3.md).

- У проверки принадлежности инвойса Heleket есть один повтор на `429` и `503`. Создание платежа и сверка не повторяются автоматически. В симуляции `503 → 200` дал одну публикацию, два `503` — ни одной. [Клиент Heleket](../../../../src/main/java/cs/youtrade/payment/util/heleket/HeleketCommunicationEndpoint.java) (стр. 35–49, 69–79), [регрессии](../../../../src/test/java/cs/youtrade/payment/trybit/TrybitApiContractTest.java) (стр. 103–139).
- Общие типы, модель и контракт события вынесены в `api`, который не зависит от HTTP и `finance`. В графе собранных классов нет прямого или транзитивного пути из `finance` к `controller`. [DTO события](../../../../src/main/java/cs/youtrade/payment/api/event/UserPaymentProcedureDto.java) (стр. 1–22), [проверка `jdeps`](../testing/results.md) (раздел «Повтор после review-2»).
- Maven — 67 прошли, один боевой пропущен. Postman — пять из пяти проверок. Живые провайдеры и реальные читатели Redis не проверялись. [Отчёт](../testing/results.md) (раздел «Повтор после review-2»).
