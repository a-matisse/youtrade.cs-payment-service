# PS-003 · Исправление Docker-сборки

Основа — `6e0acfd103ade27f4886264026a92e42e0457f74`. Реализация соответствует [плану](../architecture/plan.md).

В [Dockerfile](../../../../Dockerfile) (стр. 8–15) обе схемы из `docs/tasks/PS-001/api/` копируются в образ до `mvn clean package`. Это пути, которые использует [FinanceSchemaContractTest](../../../../src/test/java/cs/youtrade/payment/finance/FinanceSchemaContractTest.java) (стр. 19, 24–27, 76–77). В [правилах QA](../../../agent-instructions/operations/local-qa.md) закреплена проверка Dockerfile при изменении входов сборки и тестов, зависимостей, артефакта или способа запуска.

`docker build --progress=plain --iidfile target/ps003-docker-image.iid <изолированный-контекст>` завершился с кодом 0 с синтетическим `default.env`, без Maven-профиля и без отключения тестов. В образе есть обе схемы и JAR. В [сводке проверки](../../../../target/ps003-docker-verification.txt) приведены результаты из свежих XML Surefire образа (`/app/target/surefire-reports`). Из 67 тестов 61 прошёл, в том числе все 3 теста финконтрактов. Пять тестов с HTTP-симуляцией Trybit и один тест с реальным API пропущены. Сервис и боевые интеграции не запускались. Код и контракты сервиса не менялись.
