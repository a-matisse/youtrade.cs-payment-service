# Документация платёжного сервиса

[Инструкции для агентов](agent-instructions/README.md) · [Настройка и запуск](../README.md) · [Карта развития](roadmap/roadmap.md) · [Идеи и отложенные проверки](roadmap/backlog.md)

## Справочники

- [Подключение к HTTP API и Redis](reference/payment-api.md)
- [Провайдеры и источники финансовых данных](reference/payment-providers.md)
- [Точность денежных расчётов](reference/financial-precision.md)
- [OpenAPI сверки](tasks/PS-001/api/finance.openapi.json) · [JSON Schema события Redis](tasks/PS-001/api/payment-event.schema.json)

## Задачи по веткам

В [каталоге задач](tasks/) собраны планы, изменения контрактов, раунды реализации и ревью, проверки и учёт. Промежуточные резюме прежних раундов сохранены в подразделах history. Номера строк и состав исторических проверок относятся к указанным в отчётах версиям. Ссылки на target требуют локальных артефактов, ссылки на соседние проекты — соответствующих рабочих копий.

| Задача | План | Контракт | Результат |
| --- | --- | --- | --- |
| [PS-008](tasks/PS-008/) | [Сверка кошельков](tasks/PS-008/architecture/plan.md) | [API](tasks/PS-008/api/changes.md) | [Итог](tasks/PS-008/result.md) |
| [PS-007](tasks/PS-007/) | [Запрет создания счетов Trybit](tasks/PS-007/architecture/plan.md) | [API](tasks/PS-007/api/changes.md) | [Итог](tasks/PS-007/result.md) |
| [PS-006](tasks/PS-006/) | [Единая точность расчётов](tasks/PS-006/architecture/plan.md) | [Переход потребителей](tasks/PS-006/api/changes.md) | [Итог](tasks/PS-006/result.md) |
| [PS-005](tasks/PS-005/) | [DMpay для Steam Top-Up](tasks/PS-005/architecture/plan.md) | [API](tasks/PS-005/api/changes.md) | [Итог](tasks/PS-005/result.md) |
| [PS-004](tasks/PS-004/) | [Platega и котировки](tasks/PS-004/architecture/plan.md) | [HTTP и Redis](tasks/PS-004/api/changes.md) | [Итог](tasks/PS-004/result.md) |
| [PS-003](tasks/PS-003/) | [Входы Maven в Docker](tasks/PS-003/architecture/plan.md) | Без изменения API | [Итог](tasks/PS-003/result.md) |
| [PS-001](tasks/PS-001/) | [Финансовая сверка](tasks/PS-001/architecture/plan.md) | [HTTP и Redis](tasks/PS-001/api/changes.md) | [Итог](tasks/PS-001/result.md) |

## Работы в main

- [27.12.2026 · Регламент и перенос документации](maintenance/2026-12/2026-12-27-agents-port/result.md)
- [26.12.2026 · Пропуск оплаты DMpay](maintenance/2026-12/2026-12-26-dmpay/result.md) · [Поручение Steam Top-Up](maintenance/2026-12/2026-12-26-dmpay/steam-topup.md)
- [11.12.2026 · Первая адаптация правил](maintenance/2026-12/2026-12-11-agents-port/result.md)

## Архив патчей

- 28.11.2026 · [Время оплаты TryBit в событиях Redis](archive/patch-20261128/api-update-20261128/payment-paid-at.md)
- 25.11.2026 · [Проекты lis-tm и twister-pay в запросах и событиях](archive/patch-20261125/api-update-20261125/payment-projects.md) · [Выкладка и проверка](archive/patch-20261125/deployment.md) · [Настройки вебхуков Nginx](archive/patch-20261125/nginx-payment-webhooks.md)
