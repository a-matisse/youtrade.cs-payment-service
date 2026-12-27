# PS-005 — раунд 2

База main e4d1fcc8003b1cc4e641d35c4ddd4f528d61199f. Проверять git diff main и git ls-files --others --exclude-standard целиком. К [раунду 1](summary-1.md) добавлены два прикладных результата, отчёты и регрессии [ревью](review-1.md).

- R1. Lua возвращает сохранённый статус, спор фиксируется и после credited. Тесты refreshKeepsConfirmedStateOnDispute и pendingRefreshCannotReversePayment.
- R2. После повторного POST при INTENT текущий GET сверяется с неизменяемой привязкой. Тест lostConnectionThenReplayedCreationChecksCurrentStatus обрывает ответ и возвращает отмену при проверке.
- R3. README, раздел DMpay, разделяет тестовый контекст Docker и рабочий каталог запуска.
- R4. DmpayCheckout и DmpayResult отделяют HTTP DTO от сервиса.

Повторены команды первого раунда. [Maven](../../../../target/ps005-test.log), раздел Results — 156 тестов, пропущен только live. [DMpay XML](../../../../target/surefire-reports/TEST-cs.youtrade.payment.dmpay.DmpayContractTest.xml) — 23 успешных. [Docker](../../../../target/ps005-docker.log) — сборка с отключённым DMpay и тестовым default.env.
