# PS-005 — раунд 1

Разработчик, база main e4d1fcc8003b1cc4e641d35c4ddd4f528d61199f. Проверять git diff main и все пути git ls-files --others --exclude-standard в PS-005. Состав — .env.example, README, docs, src/main, src/test. Рабочий .env исключён.

Реализованы [план](../architecture/plan.md) и [контракт бота](../api/changes.md). Сохранены ключи и скрипт Platega, добавлены отдельные состояния DMpay и общий расчёт Redis slot. Действующие конструкторы PaymentProject сохранены, Spring явно привязан к полному конструктору после обнаруженной тестами регрессии.

JDK 25, Maven 3.9.16, mvn -o test с dmpay.test.redis.port и platega.test.redis.port 36557, trybit.test.base-url=http://127.0.0.1:36558/trybit/v2, trybit.live-check=false. [Журнал](../../../../target/ps005-test.log), раздел Results и XML target/surefire-reports. 152 теста, ошибок нет, пропуск только TrybitLiveApiTest. Реальный кабинет и бот не затрагивались.
