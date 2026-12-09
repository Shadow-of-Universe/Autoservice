-- =============================================================
--  Лабораторная работа 2: Триггеры — Автосервис
--  Адаптировано под ЛР6–ЛР7: идемпотентная установка и SECURITY DEFINER
--  для корректной работы под ролью оператора (as_operator).
-- =============================================================
\set ON_ERROR_STOP on
BEGIN;

-- -------------------------------------------------------------
-- ТРИГГЕР 1: Пересчёт total_cost заказа (услуги + запчасти − скидка)
-- -------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.trg_recalc_total_cost()
RETURNS TRIGGER LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_catalog AS $$
DECLARE
    v_order_id       INT;
    v_services_total NUMERIC(12,2);
    v_parts_total    NUMERIC(12,2);
    v_discount_pct   NUMERIC(4,2);
BEGIN
    v_order_id := COALESCE(NEW.order_id, OLD.order_id);

    SELECT COALESCE(SUM(quantity * unit_price), 0)
      INTO v_services_total
      FROM public.order_services
     WHERE order_id = v_order_id;

    SELECT COALESCE(SUM(quantity * unit_price), 0)
      INTO v_parts_total
      FROM public.order_spare_parts
     WHERE order_id = v_order_id;

    SELECT COALESCE(card.discount_pct, 0)
      INTO v_discount_pct
      FROM public.service_orders AS ord
      JOIN public.cars           AS car  ON car.car_id    = ord.car_id
      LEFT JOIN public.discount_cards AS card ON card.client_id = car.client_id
     WHERE ord.order_id = v_order_id;

    UPDATE public.service_orders
       SET total_cost = ROUND((v_services_total + v_parts_total) * (1 - v_discount_pct / 100.0), 2)
     WHERE order_id = v_order_id;

    RETURN COALESCE(NEW, OLD);
END;
$$;

DROP TRIGGER IF EXISTS trg_after_os_change ON public.order_services;
CREATE TRIGGER trg_after_os_change
AFTER INSERT OR UPDATE OR DELETE ON public.order_services
FOR EACH ROW EXECUTE FUNCTION public.trg_recalc_total_cost();

DROP TRIGGER IF EXISTS trg_after_osp_change ON public.order_spare_parts;
CREATE TRIGGER trg_after_osp_change
AFTER INSERT OR UPDATE OR DELETE ON public.order_spare_parts
FOR EACH ROW EXECUTE FUNCTION public.trg_recalc_total_cost();

-- -------------------------------------------------------------
-- ТРИГГЕР 2: Контроль остатка и списание/возврат запчастей со склада
-- -------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.trg_decrease_stock()
RETURNS TRIGGER LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_catalog AS $$
DECLARE
    v_stock_available INT;
    v_part_name       VARCHAR(40);
    v_qty_delta       INT;
BEGIN
    IF TG_OP = 'UPDATE' THEN
        v_qty_delta := NEW.quantity - OLD.quantity;
    ELSE
        v_qty_delta := NEW.quantity;
    END IF;

    IF v_qty_delta = 0 THEN
        RETURN NEW;
    END IF;

    SELECT stock_qty, spare_part_name
      INTO v_stock_available, v_part_name
      FROM public.spare_parts
     WHERE spare_part_id = NEW.spare_part_id;

    IF NOT FOUND THEN
        RAISE EXCEPTION 'Запчасть с ID=% не найдена на складе', NEW.spare_part_id;
    END IF;

    IF v_qty_delta > 0 AND v_stock_available < v_qty_delta THEN
        RAISE EXCEPTION 'Запчасти "%" недостаточно. На складе: %, требуется: %',
            v_part_name, v_stock_available, v_qty_delta;
    END IF;

    UPDATE public.spare_parts
       SET stock_qty = stock_qty - v_qty_delta
     WHERE spare_part_id = NEW.spare_part_id;

    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_before_part_update ON public.order_spare_parts;
DROP TRIGGER IF EXISTS trg_before_part_insert ON public.order_spare_parts;
CREATE TRIGGER trg_before_part_insert
BEFORE INSERT OR UPDATE OF quantity ON public.order_spare_parts
FOR EACH ROW EXECUTE FUNCTION public.trg_decrease_stock();

CREATE OR REPLACE FUNCTION public.trg_return_stock()
RETURNS TRIGGER LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_catalog AS $$
BEGIN
    UPDATE public.spare_parts
       SET stock_qty = stock_qty + OLD.quantity
     WHERE spare_part_id = OLD.spare_part_id;

    RETURN OLD;
END;
$$;

DROP TRIGGER IF EXISTS trg_before_part_delete ON public.order_spare_parts;
CREATE TRIGGER trg_before_part_delete
BEFORE DELETE ON public.order_spare_parts
FOR EACH ROW EXECUTE FUNCTION public.trg_return_stock();

-- -------------------------------------------------------------
-- ТРИГГЕР 3: Запрет изменения оплаченного заказа
-- -------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.trg_lock_paid_order()
RETURNS TRIGGER LANGUAGE plpgsql AS $$
BEGIN
    IF OLD.payment_state = TRUE AND NEW.payment_state = TRUE THEN
        RAISE EXCEPTION 'Заказ №% уже оплачен и не может быть изменён', OLD.order_id;
    END IF;

    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_before_order_update ON public.service_orders;
CREATE TRIGGER trg_before_order_update
BEFORE UPDATE ON public.service_orders
FOR EACH ROW EXECUTE FUNCTION public.trg_lock_paid_order();

-- -------------------------------------------------------------
-- ТРИГГЕР 4: Присвоение статуса постоянного клиента (3+ оплаченных заказа)
-- -------------------------------------------------------------
CREATE OR REPLACE FUNCTION public.trg_mark_regular()
RETURNS TRIGGER LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_catalog AS $$
DECLARE
    v_client_id         INT;
    v_paid_orders_count INT;
BEGIN
    SELECT car.client_id
      INTO v_client_id
      FROM public.cars AS car
     WHERE car.car_id = NEW.car_id;

    SELECT COUNT(*)
      INTO v_paid_orders_count
      FROM public.service_orders AS ord
      JOIN public.cars           AS car ON car.car_id = ord.car_id
     WHERE car.client_id = v_client_id
       AND ord.payment_state = TRUE;

    IF v_paid_orders_count >= 3 THEN
        UPDATE public.clients
           SET is_regular = TRUE
         WHERE client_id = v_client_id
           AND is_regular = FALSE;
    END IF;

    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_after_order_paid ON public.service_orders;
CREATE TRIGGER trg_after_order_paid
AFTER UPDATE OF payment_state ON public.service_orders
FOR EACH ROW
WHEN (NEW.payment_state = TRUE)
EXECUTE FUNCTION public.trg_mark_regular();

-- -------------------------------------------------------------
-- ТРИГГЕР 5: Аудит изменения статуса оплаты
-- -------------------------------------------------------------
CREATE TABLE IF NOT EXISTS public.payment_audit (
    audit_id   SERIAL    PRIMARY KEY,
    order_id   INT       NOT NULL,
    old_state  BOOLEAN,
    new_state  BOOLEAN,
    changed_by TEXT      NOT NULL DEFAULT current_user,
    changed_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE OR REPLACE FUNCTION public.trg_log_payment()
RETURNS TRIGGER LANGUAGE plpgsql SECURITY DEFINER SET search_path = public, pg_catalog AS $$
BEGIN
    IF OLD.payment_state IS DISTINCT FROM NEW.payment_state THEN
        INSERT INTO public.payment_audit(order_id, old_state, new_state, changed_by)
        VALUES (
            NEW.order_id,
            OLD.payment_state,
            NEW.payment_state,
            COALESCE(NULLIF(current_setting('app.username', true), ''), session_user::text)
        );
    END IF;

    RETURN NEW;
END;
$$;

DROP TRIGGER IF EXISTS trg_after_payment_update ON public.service_orders;
CREATE TRIGGER trg_after_payment_update
AFTER UPDATE OF payment_state ON public.service_orders
FOR EACH ROW EXECUTE FUNCTION public.trg_log_payment();

COMMIT;
