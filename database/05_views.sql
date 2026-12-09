-- =============================================================
--  Лабораторная работа 4: Представления — Автосервис
-- =============================================================

-- -----------------------------------------------------------
-- ПРЕДСТАВЛЕНИЕ 1: Полная информация о заказах
-- -----------------------------------------------------------
CREATE OR REPLACE VIEW v_orders_full AS
SELECT
-- ордеры
    ord.order_id,
    ord.account_no,
    ord.service_date,
    ord.reason,
    ord.defects,
    ord.total_cost,
    ord.payment_state,
    -- Автомобиль
    car.car_number,
    car.car_mark,
    car.manufacture_year,
    car.ledger_no,
    -- Клиент
    client.client_id,
    concat_ws(' ', client.last_name, client.first_name, client.middle_name) AS client_name,
    client.last_name   AS client_last_name,
    client.first_name  AS client_first_name,
    client.middle_name AS client_middle_name,
    client.phone       AS client_phone,
    client.is_regular,
    -- Работник
    worker.worker_id,
    concat_ws(' ', worker.last_name, worker.first_name, worker.middle_name) AS worker_fio,
    worker.last_name   AS worker_last_name,
    worker.first_name  AS worker_first_name,
    worker.middle_name AS worker_middle_name,
    worker.position    AS worker_position,
    worker.experience  AS worker_experience,
    -- Дисконтная карта клиента (если есть)
    card.card_id,
    card.card_no,
    card.card_holder,
    card.discount_pct  AS card_discount,
    card.card_start
FROM service_orders       AS ord
JOIN cars                 AS car    ON car.car_id       = ord.car_id
JOIN clients              AS client ON client.client_id = car.client_id
JOIN workers              AS worker ON worker.worker_id = ord.worker_id
LEFT JOIN discount_cards  AS card   ON card.client_id   = client.client_id;

COMMENT ON VIEW v_orders_full IS
    'Полная информация о заказах: клиент, авто, работник, дисконтная карта';

-- -----------------------------------------------------------
-- ПРЕДСТАВЛЕНИЕ 2: Детализация — услуги в заказе
-- -----------------------------------------------------------
CREATE OR REPLACE VIEW v_order_services_detail AS
SELECT
    ord.order_id,
    ord.account_no,
    ord.service_date,
    car.car_number,
    car.car_mark,
    concat_ws(' ', client.last_name, client.first_name, client.middle_name) AS client_name,
    srv.service_name,
    srv.service_type,
    ord_srv.quantity                    AS service_quantity,
    ord_srv.unit_price                  AS service_price,
    ord_srv.quantity * ord_srv.unit_price AS line_total
FROM order_services AS ord_srv
JOIN service_orders AS ord    ON ord.order_id       = ord_srv.order_id
JOIN services       AS srv    ON srv.service_id     = ord_srv.service_id
JOIN cars           AS car    ON car.car_id         = ord.car_id
JOIN clients        AS client ON client.client_id   = car.client_id;

COMMENT ON VIEW v_order_services_detail IS 'Детализация: список услуг по каждому заказу';

-- -----------------------------------------------------------
-- ПРЕДСТАВЛЕНИЕ 3: Детализация — запчасти в заказе
-- -----------------------------------------------------------
CREATE OR REPLACE VIEW v_order_parts_detail AS
SELECT
    ord.order_id,
    ord.account_no,
    ord.service_date,
    car.car_number,
    car.car_mark,
    concat_ws(' ', client.last_name, client.first_name, client.middle_name) AS client_name,
    part.spare_part_id,
    part.spare_part_name,
    ord_part.quantity,
    ord_part.unit_price                     AS part_price,
    ord_part.quantity * ord_part.unit_price AS line_total
FROM order_spare_parts AS ord_part
JOIN service_orders    AS ord    ON ord.order_id         = ord_part.order_id
JOIN spare_parts       AS part   ON part.spare_part_id   = ord_part.spare_part_id
JOIN cars              AS car    ON car.car_id           = ord.car_id
JOIN clients           AS client ON client.client_id     = car.client_id;

COMMENT ON VIEW v_order_parts_detail IS 'Детализация: список запчастей по каждому заказу';

-- -----------------------------------------------------------
-- ПРЕДСТАВЛЕНИЕ 4: Статистика по работникам
-- -----------------------------------------------------------
CREATE OR REPLACE VIEW v_worker_stats AS
SELECT
    worker.worker_id,
    concat_ws(' ', worker.last_name, worker.first_name, worker.middle_name) AS worker_fio,
    worker.position,
    worker.experience,
    worker.is_active,
    COUNT(ord.order_id)                                                   AS total_orders,
    COUNT(ord.order_id) FILTER (WHERE ord.payment_state = TRUE)           AS paid_orders,
    COUNT(ord.order_id) FILTER (WHERE ord.payment_state = FALSE)          AS open_orders,
    COALESCE(SUM(ord.total_cost) FILTER (WHERE ord.payment_state = TRUE), 0) AS total_revenue
FROM workers             AS worker
LEFT JOIN service_orders AS ord ON ord.worker_id = worker.worker_id
GROUP BY worker.worker_id, worker.last_name, worker.first_name, worker.middle_name,
         worker.position, worker.experience, worker.is_active;

COMMENT ON VIEW v_worker_stats IS 'Статистика по работникам: кол-во заказов и выручка';

-- -----------------------------------------------------------
-- ПРЕДСТАВЛЕНИЕ 5: Неоплаченные заказы (задолженность)
-- -----------------------------------------------------------
CREATE OR REPLACE VIEW v_unpaid_orders AS
SELECT
    ord.order_id,
    ord.account_no,
    ord.service_date,
    ord.reason,
    ord.total_cost,
    concat_ws(' ', client.last_name, client.first_name, client.middle_name) AS client_name,
    client.phone AS client_phone,
    car.car_number,
    car.car_mark,
    concat_ws(' ', worker.last_name, worker.first_name, worker.middle_name) AS worker_fio,
    (CURRENT_DATE - ord.service_date::DATE)                                 AS days_overdue
FROM service_orders AS ord
JOIN cars           AS car    ON car.car_id       = ord.car_id
JOIN clients        AS client ON client.client_id = car.client_id
JOIN workers        AS worker ON worker.worker_id = ord.worker_id
WHERE ord.payment_state = FALSE
ORDER BY ord.service_date ASC;

COMMENT ON VIEW v_unpaid_orders IS 'Неоплаченные заказы с кол-вом дней просрочки';

-- -----------------------------------------------------------
-- ПРЕДСТАВЛЕНИЕ 6: История по учётной книжке автомобиля
-- -----------------------------------------------------------
CREATE OR REPLACE VIEW v_car_ledger_history AS
SELECT
    car.ledger_no,
    car.car_number,
    car.car_mark,
    car.manufacture_year,
    concat_ws(' ', client.last_name, client.first_name, client.middle_name) AS client_name,
    card.card_no,
    card.discount_pct,
    ord.order_id,
    ord.service_date,
    ord.reason,
    ord.defects,
    ord.total_cost,
    ord.payment_state,
    concat_ws(' ', worker.last_name, worker.first_name, worker.middle_name) AS worker_fio
FROM cars                 AS car
JOIN clients              AS client ON client.client_id = car.client_id
LEFT JOIN discount_cards  AS card   ON card.client_id   = client.client_id
LEFT JOIN service_orders  AS ord    ON ord.car_id       = car.car_id
LEFT JOIN workers         AS worker ON worker.worker_id = ord.worker_id
ORDER BY car.ledger_no, ord.service_date DESC;

COMMENT ON VIEW v_car_ledger_history IS
    'История обращений по учётным книжкам: авто + клиент + его карта + заказы';

-- -----------------------------------------------------------
-- ПРЕДСТАВЛЕНИЕ 7: Клиенты с дисконтными картами
-- -----------------------------------------------------------
CREATE OR REPLACE VIEW v_clients_with_cards AS
SELECT
    client.client_id,
    client.last_name,
    client.first_name,
    client.middle_name,
    concat_ws(' ', client.last_name, client.first_name, client.middle_name) AS client_name,
    client.phone,
    client.is_regular,
    card.card_id,
    card.card_no,
    card.discount_pct,
    card.card_start,
    COUNT(car.car_id) AS cars_count
FROM clients              AS client
LEFT JOIN discount_cards  AS card ON card.client_id = client.client_id
LEFT JOIN cars            AS car  ON car.client_id  = client.client_id
GROUP BY client.client_id, client.last_name, client.first_name, client.middle_name,
         client.phone, client.is_regular,
         card.card_id, card.card_no, card.discount_pct, card.card_start;

COMMENT ON VIEW v_clients_with_cards IS
    'Клиенты с информацией о дисконтной карте и количестве автомобилей';
