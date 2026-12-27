# Исправления второго ревью Platega

Исправлены пять замечаний в рабочем дереве `PS-004` на основе `5c8d25f95a0efe8865ba05a3c4cb300fed286f8b`. [Ревью](../implementation/review-2.md) (раздел «Замечания») · [Передача раунда 3](../implementation/summary-3.md).

- Для выданного UUID прямой вебхук `CONFIRMED` или `CANCELED` с отсутствующим или чужим контекстом получает `400`. Вебхук без контекста Payment Service по неизвестному UUID получает `200` без события. [Обработчик](../../../../src/main/java/cs/youtrade/payment/service/platega/PlategaPaymentService.java) (стр. 57–79) · [Проверка Redis](../../../../src/main/java/cs/youtrade/payment/service/platega/PlategaEventPublisher.java) (стр. 65–94).
- Привязка и статус публикации хранятся по умолчанию 30 дней с выдачи счёта. Этой настройкой задаётся запас на позднее подтверждение и повторы. Запись и откат статуса сохраняют время истечения. Вебхук с контекстом Payment Service после истечения получает `503`. Перед рабочим включением нужно подтвердить максимальное окно доставки и ручного повтора для мерчанта. [Условия хранения](../api/providers/platega.md) (стр. 17–19) · [Lua](../../../../src/main/resources/redis/platega-publish.lua) (стр. 16–21).
- Диагностический вывод ответа содержит ID заказа и провайдера. Схема `PLATEGA COMPLETED` требует исходные RUB, учётную оценку в USD и её источник. Адаптер преобразует ответы Platega в проверенные Java-типы. [DTO](../../../../src/main/java/cs/youtrade/payment/controller/dto/UserPaymentCreateDto.java) (стр. 12–25) · [Схема](../../PS-001/api/payment-event.schema.json) (стр. 124–142) · [Адаптер](../../../../src/main/java/cs/youtrade/payment/util/platega/PlategaCommunicationEndpoint.java) (стр. 42–127).

Maven выполнил 94 из 95 тестов, включая 19 HTTP-сценариев Platega и все 6 сценариев на Redis 7. Пропущен боевой тест TryBit. Docker-сборка и проверка запуска JAR прошли. [Отчёт раунда 3](../testing/results.md) (раздел «Повторная проверка, раунд 3»).

Независимый раунд 3 и проверка рабочего кабинета остаются открытыми. [Передача](../implementation/summary-3.md) (раздел «Проверки и передача»).
