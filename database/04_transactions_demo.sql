-- =====================================================================
--  Лабораторная работа 3: Транзакции и SAVEPOINT / ROLLBACK TO SAVEPOINT
--  Исправлено под PostgreSQL 18 (передача order_id через \gset вместо подзапроса в CALL)
-- =====================================================================
\set ON_ERROR_STOP on

SELECT NOT EXISTS(SELECT 1 FROM public.service_orders WHERE account_no = 'ACC-TR-001') AS run_tx_demos \gset
\if :run_tx_demos

-- СЦЕНАРИЙ 1: Частичный откат позиции (клиент отказался от запчасти)
BEGIN;
    CALL public.sp_create_order(1, 1, 'Шум в двигателе', 'ACC-TR-001');
    SELECT MAX(order_id) AS last_order_id FROM public.service_orders \gset
    SAVEPOINT sp_order_created;

    CALL public.sp_add_service_to_order(:last_order_id, 1, 1::smallint);
    SAVEPOINT sp_after_services;

    CALL public.sp_add_part_to_order(:last_order_id, 1, 1::smallint);
    ROLLBACK TO SAVEPOINT sp_after_services;

    CALL public.sp_close_order(:last_order_id, 'Масло клиента');
    RELEASE SAVEPOINT sp_order_created;
COMMIT;

-- СЦЕНАРИЙ 2: Замена отсутствующей запчасти на альтернативную услугу через SAVEPOINT
BEGIN;
    CALL public.sp_create_order(2, 2, 'Сезонное ТО (тест SAVEPOINT 2)', 'ACC-TR-002');
    SELECT MAX(order_id) AS last_order_id FROM public.service_orders \gset
    CALL public.sp_add_service_to_order(:last_order_id, 4, 1::smallint);

    SAVEPOINT sp_before_parts;
    ROLLBACK TO SAVEPOINT sp_before_parts;

    CALL public.sp_add_service_to_order(:last_order_id, 3, 1::smallint);
    CALL public.sp_close_order(:last_order_id, 'Шины привезены клиентом');
COMMIT;

-- СЦЕНАРИЙ 3: Вложенные точки сохранения (поэтапный откат)
BEGIN;
    SAVEPOINT sp_before_order;
    CALL public.sp_create_order(3, 3, 'Комплексный осмотр (тест SAVEPOINT 3)', 'ACC-TR-003');
    SELECT MAX(order_id) AS last_order_id FROM public.service_orders \gset

    SAVEPOINT sp_after_order;
    CALL public.sp_add_service_to_order(:last_order_id, 1, 1::smallint);
    CALL public.sp_add_service_to_order(:last_order_id, 2, 1::smallint);

    SAVEPOINT sp_after_services;
    CALL public.sp_add_part_to_order(:last_order_id, 1, 1::smallint);
    ROLLBACK TO SAVEPOINT sp_after_services;

    RELEASE SAVEPOINT sp_after_order;
    RELEASE SAVEPOINT sp_before_order;

    CALL public.sp_close_order(:last_order_id, 'Осмотр завершён без замечаний');
COMMIT;

\endif
