# PS-003 · Входы Maven в Docker

Docker-сборка падала без двух финансовых JSON-схем, которые читает [FinanceSchemaContractTest](../../../src/test/java/cs/youtrade/payment/finance/FinanceSchemaContractTest.java) (стр. 19, 24–27, 76–77). В изолированном контексте те же 3 теста [падали без схем](../../../target/docker-schema-inputs-98d4b0350f224c8788431a5039315675/without-schemas.log) (стр. 93–96) и [проходили после их добавления](../../../target/docker-schema-inputs-98d4b0350f224c8788431a5039315675/with-schemas.log) (стр. 28–35).

[Dockerfile](../../../Dockerfile) (стр. 8–15) копирует обе схемы до запуска Maven. [Регламент QA](../../agent-instructions/operations/local-qa.md) теперь требует сверять Dockerfile с актуальными входами сборки и способом запуска сервиса и проверять затронутые шаги через `docker build`.

Docker-сборка с синтетическим `default.env` прошла. Из 67 тестов 61 прошёл, включая все 3 теста схем, и 6 тестов Trybit пропущены. В образе есть JAR и обе схемы. Запуск сервиса и интеграции с Trybit не проверялись. Команда, отчёты и проверенная версия указаны в [сводке реализации](implementation/summary-1.md).
