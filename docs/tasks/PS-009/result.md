# PS-009 · 2 января 2027 · Small

Готово к развёртыванию пользователем. На время перехода Heleket сервис принимает вебхуки с 31.58.216.51, 104.64.8.57 и 136.0.39.183, а также с прежнего 91.227.144.71. Проверки подписи и проекта сохранены. [Контроллер](../../../src/main/java/cs/youtrade/payment/controller/heleket/HeleketController.java) (стр. 37–76, 112–121).

Проверка на JDK 25, `mvn -o -B -ntp -Dtrybit.live-check=false test`, код 0. Прошли 167 из 201, включая все 6 [проверок контроллера](../../../src/test/java/cs/youtrade/payment/controller/heleket/HeleketControllerTest.java) (стр. 31–53) для обоих маршрутов, чужого IP и неверной подписи. Пропущены DmpayContractTest (21), PlategaRedisIntegrationTest (7), TrybitApiContractTest (5) и TrybitLiveApiTest (1). Локальный [отчёт Maven](../../../target/ps009-mvn.log) (стр. 73, 504), XML Surefire от 17:12 +04:00.

Внешние фильтры не проверялись. При наличии обновить их до переключения 3 января. Удалить прежний IP отдельно после подтверждения перехода. [README](../../../README.md) (стр. 44–46).
