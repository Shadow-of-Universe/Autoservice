-- =====================================================================
--  Лабораторная работа 3: Функции и хранимые процедуры — Автосервис
--  (Сценарии SAVEPOINT вынесены в 04_transactions_demo.sql)
-- =====================================================================
\set ON_ERROR_STOP on
BEGIN;

CREATE OR REPLACE FUNCTION public.fn_client_fullname(p_client_id INT)
RETURNS TEXT AS $$
    SELECT concat_ws(' ', last_name, first_name, middle_name)
      FROM public.clients
     WHERE client_id = p_client_id;
$$ LANGUAGE sql STABLE;

CREATE OR REPLACE FUNCTION public.fn_worker_fullname(p_worker_id INT)
RETURNS TEXT AS $$
    SELECT concat_ws(' ', last_name, first_name, middle_name)
      FROM public.workers
     WHERE worker_id = p_worker_id;
$$ LANGUAGE sql STABLE;

CREATE OR REPLACE PROCEDURE public.sp_create_order(
    p_car_id     INT,
    p_worker_id  INT,
    p_reason     VARCHAR(40),
    p_account_no VARCHAR(20) DEFAULT NULL
)
LANGUAGE plpgsql AS $$
DECLARE
    v_order_id     INT;
    v_client_name  TEXT;
    v_worker_name  TEXT;
    v_discount_pct NUMERIC(4,2);
BEGIN
    SELECT concat_ws(' ', client.last_name, client.first_name, client.middle_name),
           COALESCE(card.discount_pct, 0)
      INTO v_client_name, v_discount_pct
      FROM public.cars            AS car
      JOIN public.clients         AS client ON client.client_id = car.client_id
      LEFT JOIN public.discount_cards AS card ON card.client_id = client.client_id
     WHERE car.car_id = p_car_id;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Автомобиль с ID=% не найден', p_car_id;
    END IF;

    SELECT concat_ws(' ', worker.last_name, worker.first_name, worker.middle_name)
      INTO v_worker_name
      FROM public.workers AS worker
     WHERE worker.worker_id = p_worker_id
       AND worker.is_active = TRUE;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Работник ID=% не найден или неактивен', p_worker_id;
    END IF;

    INSERT INTO public.service_orders(car_id, worker_id, reason, account_no)
    VALUES (p_car_id, p_worker_id, p_reason, p_account_no)
    RETURNING order_id INTO v_order_id;

    RAISE NOTICE 'Заказ #% создан. Клиент: %, скидка: %%%, работник: %',
        v_order_id, v_client_name, v_discount_pct, v_worker_name;
END;
$$;

CREATE OR REPLACE PROCEDURE public.sp_add_service_to_order(
    p_order_id   INT,
    p_service_id INT,
    p_quantity   SMALLINT      DEFAULT 1,
    p_price      NUMERIC(12,2) DEFAULT NULL
)
LANGUAGE plpgsql AS $$
DECLARE
    v_is_paid      BOOLEAN;
    v_service_name VARCHAR(20);
    v_unit_price   NUMERIC(12,2);
BEGIN
    SELECT payment_state
      INTO v_is_paid
      FROM public.service_orders
     WHERE order_id = p_order_id;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Заказ #% не найден', p_order_id;
    END IF;
    IF v_is_paid THEN
        RAISE EXCEPTION 'Заказ #% уже оплачен и закрыт для изменений', p_order_id;
    END IF;

    SELECT service_name, COALESCE(p_price, base_price)
      INTO v_service_name, v_unit_price
      FROM public.services
     WHERE service_id = p_service_id;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Услуга с ID=% не найдена', p_service_id;
    END IF;

    INSERT INTO public.order_services(order_id, service_id, quantity, unit_price)
    VALUES (p_order_id, p_service_id, p_quantity, v_unit_price)
    ON CONFLICT (order_id, service_id)
    DO UPDATE SET quantity   = EXCLUDED.quantity,
                  unit_price = EXCLUDED.unit_price;

    RAISE NOTICE 'Услуга "%" × % @ % руб. добавлена в заказ #%',
        v_service_name, p_quantity, v_unit_price, p_order_id;
END;
$$;

CREATE OR REPLACE PROCEDURE public.sp_add_part_to_order(
    p_order_id      INT,
    p_spare_part_id INT,
    p_quantity      SMALLINT      DEFAULT 1,
    p_price         NUMERIC(12,2) DEFAULT NULL
)
LANGUAGE plpgsql AS $$
DECLARE
    v_is_paid    BOOLEAN;
    v_part_name  VARCHAR(40);
    v_unit_price NUMERIC(12,2);
BEGIN
    SELECT payment_state
      INTO v_is_paid
      FROM public.service_orders
     WHERE order_id = p_order_id;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Заказ #% не найден', p_order_id;
    END IF;
    IF v_is_paid THEN
        RAISE EXCEPTION 'Заказ #% уже оплачен и закрыт для изменений', p_order_id;
    END IF;

    SELECT spare_part_name, COALESCE(p_price, unit_cost)
      INTO v_part_name, v_unit_price
      FROM public.spare_parts
     WHERE spare_part_id = p_spare_part_id;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Запчасть с ID=% не найдена', p_spare_part_id;
    END IF;

    INSERT INTO public.order_spare_parts(order_id, spare_part_id, quantity, unit_price)
    VALUES (p_order_id, p_spare_part_id, p_quantity, v_unit_price)
    ON CONFLICT (order_id, spare_part_id)
    DO UPDATE SET quantity   = EXCLUDED.quantity,
                  unit_price = EXCLUDED.unit_price;

    RAISE NOTICE 'Запчасть "%" × % @ % руб. добавлена в заказ #%',
        v_part_name, p_quantity, v_unit_price, p_order_id;
END;
$$;

CREATE OR REPLACE PROCEDURE public.sp_close_order(
    p_order_id INT,
    p_defects  VARCHAR(40) DEFAULT NULL
)
LANGUAGE plpgsql AS $$
DECLARE
    v_is_paid    BOOLEAN;
    v_total_cost NUMERIC(12,2);
BEGIN
    SELECT payment_state
      INTO v_is_paid
      FROM public.service_orders
     WHERE order_id = p_order_id;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Заказ #% не найден', p_order_id;
    END IF;
    IF v_is_paid THEN
        RAISE EXCEPTION 'Заказ #% уже оплачен', p_order_id;
    END IF;

    UPDATE public.service_orders
       SET payment_state = TRUE,
           defects       = COALESCE(p_defects, defects)
     WHERE order_id = p_order_id
    RETURNING total_cost INTO v_total_cost;

    RAISE NOTICE 'Заказ #% закрыт. Итого к оплате: % руб.', p_order_id, v_total_cost;
END;
$$;

COMMIT;
