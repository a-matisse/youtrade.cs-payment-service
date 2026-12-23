# Документация платёжного сервиса

[Краткая инструкция по подключению к API и Redis](payment-api.md)

## PS-007

- [Запрет создания счетов Trybit](PS-007/api/changes.md)

## PS-006

- [Единая точность расчётов и переход потребителей](PS-006/api/changes.md)

## PS-005

- [DMpay для Steam Top-Up](PS-005/api/changes.md)

## PS-004

- [Platega, котировки и события для потребителей](PS-004/api/changes.md)
- [Архитектурный план](PS-004/architecture/plan.md)

## PS-001

- [Изменения HTTP и Redis для потребителей](PS-001/api/changes.md)
- [Каталог провайдеров и источников финансовых данных](payment-providers.md)

## Патч от 28.11.2026

- [Время оплаты TryBit в событиях Redis](patch-20261128/api-update-20261128/payment-paid-at.md)

## Патч от 25.11.2026

Сервис поддерживает два проекта, `lis-tm` и `twister-pay`. Патч меняет создание платежей и добавляет проект в события Redis.

- [Контракт для клиентов API и потребителей Redis](patch-20261125/api-update-20261125/payment-projects.md)
- [Порядок выкладки и проверки](patch-20261125/deployment.md)

Настройки провайдеров и команды для локальной проверки приведены в [README сервиса](../README.md).
