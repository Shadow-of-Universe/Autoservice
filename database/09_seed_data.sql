-- =====================================================================
--  Тестовые данные — Автосервис (загружаются только в пустую БД)
-- =====================================================================
\set ON_ERROR_STOP on

SELECT NOT EXISTS(SELECT 1 FROM public.clients) AS need_seed \gset
\if :need_seed

BEGIN;

INSERT INTO public.clients(last_name, first_name, middle_name, phone, email, is_regular) VALUES
    ('Петров',    'Иван',     'Михайлович',    '+7-901-100-0001', 'petrov@mail.ru',     FALSE),
    ('Сидорова',  'Мария',    'Сергеевна',     '+7-901-100-0002', 'sidorova@gmail.com', FALSE),
    ('Васильев',  'Олег',     'Петрович',      '+7-901-100-0003', NULL,                 FALSE),
    ('Кузнецов',  'Андрей',   'Владимирович',  '+7-901-100-0004', 'kuznetsov@ya.ru',   TRUE),
    ('Морозова',  'Светлана', 'Дмитриевна',    '+7-901-100-0005', NULL,                 TRUE);

INSERT INTO public.discount_cards(client_id, card_no, card_holder, discount_pct, card_start) VALUES
    (4, 100001, 'Кузнецов Андрей Владимирович', 10.00, '2022-01-15'),
    (5, 100002, 'Морозова Светлана Дмитриевна',  7.50, '2021-06-01');

INSERT INTO public.cars(client_id, car_number, car_mark, manufacture_year, car_comment, ledger_no) VALUES
    (1, 'А123БВ77', 'Toyota Camry',    2019, NULL,                 100001),
    (1, 'О456ПР77', 'Honda Accord',    2021, 'Тёмно-синий',        100002),
    (2, 'В789ГД99', 'Kia Rio',         2020, NULL,                 100003),
    (3, 'Е321ЖЗ77', 'Lada Vesta',      2022, 'После ДТП',          100004),
    (4, 'И654КЛ50', 'BMW 5 Series',    2018, 'Дизель',             100005),
    (5, 'М987НО78', 'Hyundai Tucson',  2023, NULL,                 100006);

INSERT INTO public.workers(last_name, first_name, middle_name, position, experience, is_active) VALUES
    ('Алексеев', 'Дмитрий', 'Сергеевич',   'Автомеханик',   '8 лет',   TRUE),
    ('Борисов',  'Антон',   'Игоревич',    'Автомеханик',   '5 лет',   TRUE),
    ('Власов',   'Николай', 'Борисович',   'Шиномонтажник', '3 года',  TRUE),
    ('Громов',   'Сергей',  'Витальевич',  'Диагност',      '10 лет',  TRUE),
    ('Данилов',  'Юрий',    'Петрович',    'Слесарь',       '12 лет',  FALSE);

INSERT INTO public.services(service_name, service_type, base_price) VALUES
    ('Замена масла',        'ТО',          2500.00),
    ('Замена фильтра воз.', 'ТО',           800.00),
    ('Балансировка',        'Шиномонтаж',  1500.00),
    ('Шиномонтаж 4 кол.',   'Шиномонтаж',  3200.00),
    ('Диагностика ДВС',     'Диагностика', 1800.00),
    ('Регул. сх./разв.',    'Геометрия',   3500.00),
    ('Замена торм. кол.',   'Ремонт',      2200.00),
    ('Промывка инжектора',  'ТО',          2800.00);

INSERT INTO public.spare_parts(spare_part_name, unit_cost, stock_qty) VALUES
    ('Масло 5W-30 4л',          2800.00, 50),
    ('Фильтр масляный Toyota',   450.00, 30),
    ('Фильтр воздушный Kia',     380.00, 25),
    ('Тормоз. колодки пер. BMW', 4200.00, 10),
    ('Тормоз. колодки зад. BMW', 3100.00,  8),
    ('Свечи зажигания 4 шт.',   1200.00, 20),
    ('Фильтр салонный',          320.00, 40),
    ('Ремень ГРМ',              2600.00,  5),
    ('Антифриз 1л',              350.00, 15),
    ('Шина 205/55 R16',         4500.00,  0);

INSERT INTO public.service_orders(car_id, worker_id, reason, service_date, account_no) VALUES
    (1, 1, 'Плановое ТО',               NOW()-INTERVAL '20 days', 'ACC-2024-001'),
    (2, 2, 'Шум при торможении',         NOW()-INTERVAL '15 days', 'ACC-2024-002'),
    (3, 3, 'Шиномонтаж сезонный',        NOW()-INTERVAL '10 days', 'ACC-2024-003'),
    (4, 4, 'Плохой запуск',              NOW()-INTERVAL '7 days',  'ACC-2024-004'),
    (5, 1, 'Регламентное обслуживание',  NOW()-INTERVAL '5 days',  'ACC-2024-005'),
    (6, 2, 'Замена тормозных колодок',   NOW()-INTERVAL '3 days',  'ACC-2024-006'),
    (1, 4, 'Диагностика',               NOW()-INTERVAL '1 day',   'ACC-2024-007'),
    (1, 1, 'ТО после диагностики',       NOW(),                    'ACC-2024-008');

INSERT INTO public.order_services(order_id, service_id, quantity, unit_price) VALUES
    (1, 1, 1, 2500.00), (1, 2, 1,  800.00),
    (2, 7, 1, 2200.00),
    (3, 4, 1, 3200.00), (3, 3, 1, 1500.00),
    (4, 5, 1, 1800.00), (4, 8, 1, 2800.00),
    (5, 1, 1, 2500.00), (5, 3, 1, 1500.00), (5, 6, 1, 3500.00),
    (6, 7, 1, 2200.00),
    (7, 5, 1, 1800.00),
    (8, 1, 1, 2500.00), (8, 2, 1,  800.00);

INSERT INTO public.order_spare_parts(order_id, spare_part_id, quantity, unit_price) VALUES
    (1, 1, 1, 2800.00), (1, 2, 1, 450.00), (1, 7, 1, 320.00),
    (2, 4, 1, 4200.00),
    (4, 6, 1, 1200.00),
    (5, 1, 1, 2800.00), (5, 2, 1, 450.00), (5, 9, 2, 350.00),
    (6, 5, 1, 3100.00),
    (8, 1, 1, 2800.00), (8, 2, 1, 450.00);

UPDATE public.service_orders
   SET payment_state = TRUE, defects = 'Дефектов не выявлено'
 WHERE order_id IN (1, 3, 5, 6, 7);

UPDATE public.service_orders
   SET payment_state = TRUE, defects = 'Износ ГРМ — рекомендуется замена'
 WHERE order_id = 4;

INSERT INTO public.discount_cards(client_id, card_no, card_holder, discount_pct, card_start)
VALUES (1, 100003, 'Петров Иван Михайлович', 5.00, CURRENT_DATE);

COMMIT;

\endif
