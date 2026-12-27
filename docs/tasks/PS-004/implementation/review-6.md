# PS-004 — независимое ревью, раунд 6

**Итог: требуется исправление.** Получатель — разработчик `PS-004`. Проверьте собственно IDN-метки, а не только результат их преобразования в ASCII, и передайте новый снимок с регрессией.

## Проверенная версия

Ветка `PS-004`, основа и HEAD `5c8d25f95a0efe8865ba05a3c4cb300fed286f8b`. Совпали [diff относительно основы](../../../../target/ps004-review6/tracked.diff), [22 изменённых и 51 новый путь](../../../../target/ps004-review6/reviewed-paths.txt) и все 104 входа Maven из [передачи](summary-6.md). После раунда 5 изменились только два входа Maven — валидация адреса и HTTP-тест. [Сверка](../../../../target/ps004-review6/handoff-compare.txt) (стр. 1–8) · [Манифест снимка](../../../../target/ps004-review6/reviewed-inputs.sha256), SHA-256 `0E06E8CBC08CF5D97C891768E51C3DAB9FC68EC40775F47214EA4BF105E8D76A`.

## Замечание

**[P3] Отклоняйте недопустимые IDN-метки до обращения к Platega.** После снятия общего запрета на пунктуацию `fixture@col·egi.cat` проходит проверку, хотя средняя точка допустима только между двумя `l`. Проверка также пропускает некорректную ACE-метку в `fixture@xn--a.example`: `IDN.toASCII` оставляет её без проверки декодирования. В обоих случаях локальная фикстура получила запросы котировки и выставления счёта, а клиент — `200` вместо `400`. Проверяйте допустимость меток, сохраняя передачу допустимого `fixture@col·legi.cat` без изменений. [Проверка домена](../../../../src/main/java/cs/youtrade/payment/service/platega/PlategaPaymentService.java) (стр. 159–166) · [Контракт](../api/changes.md) (стр. 37, 47) · [Правило проекта](../../../agent-instructions/project/payments.md) · [RFC 5892](https://www.rfc-editor.org/rfc/rfc5892#appendix-A.3) · [RFC 5890](https://www.rfc-editor.org/rfc/rfc5890#section-2.3.2.1) · [Проба](../../../../target/ps004-review6/email-probe.log) (стр. 11, 23, 27, 31, 35).

## Проверки и ограничения

- `git diff --check` от основы и `git diff --no-index --check -- NUL` по 51 новому файлу: пробельных ошибок нет. [Журнал](../../../../target/ps004-review6/diff-check.log) (стр. 1–52).
- Независимый `mvn test` на JDK Corretto 25.0.4.1 и Maven 3.9.16: 104 из 117 тестов прошли, падений и ошибок нет. Прошли все 34 HTTP-сценария Platega; 7 Redis-сценариев, 5 сценариев симуляции и боевой TryBit были пропущены. Отдельный прогон с Postman выполнил все 6 сценариев Heleket/TryBit. [Команды и коды выхода](../../../../target/ps004-review6/commands.txt) (стр. 1–7) · [Журнал Maven](../../../../target/ps004-review6/maven-test.log) (стр. 193–201, 219, 342–345) · [XML симуляции](../../../../target/ps004-review6/work/target/surefire-reports/TEST-cs.youtrade.payment.trybit.TrybitApiContractTest.xml) (стр. 2). Симуляция остановлена, временный диск снят.
- Redis и Docker независимо не повторены: [доступ к Docker Engine запрещён](../../../../target/ps004-review6/docker-version.log) (стр. 10). Сверены [XML Redis разработчика](../../../../target/ps004-qa-round6/work/target/surefire-reports/TEST-cs.youtrade.payment.platega.PlategaRedisIntegrationTest.xml) (стр. 2, 7 из 7) и [отчёт о сборке и запуске образа](../testing/results.md) (раздел «Повторная проверка, раунд 6»). Рабочий кабинет, публичная доставка и действующие потребители не проверялись; действуют [условия включения](../api/changes.md) (стр. 59–63). Продуктовый код, тесты и индекс не менялись.
