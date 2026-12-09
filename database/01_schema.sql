-- =============================================================
--  Лабораторная работа 1: Схема данных «Автосервис» — Вариант 74
--  3НФ | 9 сущностей | Искусственные ключи (SERIAL)
--  Нет связей М:М | Нет циклов | 1:1 устранена (ledger_no в cars)
-- =============================================================

-- Создание БД (от суперпользователя вне autoservice_db):
-- DROP DATABASE IF EXISTS autoservice_db;
-- CREATE DATABASE autoservice_db ENCODING 'UTF8';
-- \c autoservice_db

-- =============================================================
-- 1. КЛИЕНТЫ
--    Поля: ClientName (№1) — разбит на части
-- =============================================================
CREATE TABLE clients (
    client_id    SERIAL       PRIMARY KEY,
    last_name    VARCHAR(40)  NOT NULL,   -- Фамилия клиента
    first_name   VARCHAR(40)  NOT NULL,   -- Имя клиента
    middle_name  VARCHAR(40),             -- Отчество клиента (может отсутствовать)
    phone        VARCHAR(20),
    email        VARCHAR(100),
    is_regular   BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at   TIMESTAMP    NOT NULL DEFAULT NOW()
);

COMMENT ON TABLE clients IS 'Клиенты автосервиса. ФИО разбито на составные части (3НФ).';
COMMENT ON COLUMN clients.last_name   IS 'Фамилия клиента';
COMMENT ON COLUMN clients.first_name  IS 'Имя клиента';
COMMENT ON COLUMN clients.middle_name IS 'Отчество клиента (необязательно)';

-- =============================================================
-- 2. ДИСКОНТНЫЕ КАРТЫ
--    Поля: CardNo (№9), CardHolder (№10), CardDiscount (№11),
--          CardStart (№12), CadrNo (№24)
--    Связь: client_id FK → clients (карта принадлежит клиенту).
--    UNIQUE на client_id: у клиента не более одной карты.
--    Нет цикла: discount_cards → clients, но service_orders
--    НЕ ссылается на discount_cards напрямую —
--    скидка получается через: orders → cars → clients → discount_cards
-- =============================================================
CREATE TABLE discount_cards (
    card_id      SERIAL        PRIMARY KEY,
    client_id    INT           NOT NULL UNIQUE          -- 1 карта на 1 клиента
        REFERENCES clients(client_id)
        ON UPDATE CASCADE ON DELETE CASCADE,
    card_no      INT           NOT NULL UNIQUE,         -- CardNo / CadrNo
    card_holder  VARCHAR(40)   NOT NULL,                -- CardHolder (дублирует ФИО, может отличаться)
    discount_pct NUMERIC(4,2)  NOT NULL
        CHECK (discount_pct BETWEEN 0 AND 100),         -- CardDiscount (%)
    card_start   DATE          NOT NULL DEFAULT CURRENT_DATE  -- CardStart
);

COMMENT ON TABLE  discount_cards         IS 'Дисконтные карты постоянных клиентов. Привязаны к клиенту через client_id.';
COMMENT ON COLUMN discount_cards.client_id   IS 'Владелец карты. UNIQUE: у клиента максимум одна карта.';
COMMENT ON COLUMN discount_cards.discount_pct IS 'Процент скидки (CardDiscount)';

-- =============================================================
-- 3. АВТОМОБИЛИ КЛИЕНТОВ
--    Поля: ClientCarNo (№2), CarMark (№3), Year (№4),
--          Comment (№5), LedgerNo (№13), CarNo (№14)
--    ledger_no слит сюда: устраняет связь 1:1 (каждый авто = 1 книжка).
-- =============================================================
CREATE TABLE cars (
    car_id           SERIAL       PRIMARY KEY,
    client_id        INT          NOT NULL
        REFERENCES clients(client_id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    car_number       VARCHAR(10)  NOT NULL UNIQUE,       -- ClientCarNo / CarNo
    car_mark         VARCHAR(20)  NOT NULL,              -- CarMark
    manufacture_year INT          NOT NULL
        CHECK (manufacture_year BETWEEN 1900 AND EXTRACT(YEAR FROM NOW())::INT),
    car_comment      VARCHAR(200),                       -- Comment
    ledger_no        INT          NOT NULL UNIQUE        -- LedgerNo (учётная книжка авто)
);

COMMENT ON TABLE  cars          IS 'Автомобили клиентов. Один клиент — много авто.';
COMMENT ON COLUMN cars.ledger_no IS 'Номер учётной книжки (1:1 с авто, слит для устранения лишней таблицы).';

-- =============================================================
-- 4. РАБОТНИКИ
--    Поля: WorkerFIO (№6) — разбит; WorkerPosition (№7); WorkerExperience (№8)
-- =============================================================
CREATE TABLE workers (
    worker_id    SERIAL       PRIMARY KEY,
    last_name    VARCHAR(40)  NOT NULL,   -- Фамилия работника  }
    first_name   VARCHAR(40)  NOT NULL,   -- Имя работника       } WorkerFIO
    middle_name  VARCHAR(40),             -- Отчество работника  }
    position     VARCHAR(20)  NOT NULL,   -- WorkerPosition
    experience   VARCHAR(40),            -- WorkerExperience
    is_active    BOOLEAN      NOT NULL DEFAULT TRUE,
    hired_at     DATE         NOT NULL DEFAULT CURRENT_DATE
);

COMMENT ON TABLE  workers            IS 'Сотрудники автосервиса. ФИО разбито на составные части (3НФ).';
COMMENT ON COLUMN workers.last_name  IS 'Фамилия работника';
COMMENT ON COLUMN workers.first_name IS 'Имя работника';
COMMENT ON COLUMN workers.middle_name IS 'Отчество работника (необязательно)';

-- =============================================================
-- 5. СПРАВОЧНИК УСЛУГ
--    Поля: ServiceName (№20), ServiceType (№16), ServicePrice (№22)
-- =============================================================
CREATE TABLE services (
    service_id    SERIAL        PRIMARY KEY,
    service_name  VARCHAR(20)   NOT NULL UNIQUE,  -- ServiceName
    service_type  VARCHAR(20)   NOT NULL,          -- ServiceType
    base_price    NUMERIC(12,2) NOT NULL CHECK (base_price >= 0)  -- ServicePrice
);

COMMENT ON TABLE services IS 'Справочник видов услуг автосервиса';

-- =============================================================
-- 6. СПРАВОЧНИК ЗАПЧАСТЕЙ
--    Поля: SparePartID (№27), SparePart (№28), Cost (№29)
-- =============================================================
CREATE TABLE spare_parts (
    spare_part_id    SERIAL        PRIMARY KEY,       -- SparePartID
    spare_part_name  VARCHAR(40)   NOT NULL UNIQUE,   -- SparePart
    unit_cost        NUMERIC(12,2) NOT NULL CHECK (unit_cost >= 0),  -- Cost
    stock_qty        INT           NOT NULL DEFAULT 0 CHECK (stock_qty >= 0)
);

COMMENT ON TABLE spare_parts IS 'Справочник запчастей. unit_cost — цена закупки/розницы.';

-- =============================================================
-- 7. ЗАКАЗЫ (ОБРАЩЕНИЯ)
--    Поля: Reason (№15), ServiceDate (№17), Defects (№18),
--          AccountNo (№19), Cost-итого (№25), PaymentState (№26)
--    Скидка НЕ хранится здесь: берётся из discount_cards через
--    цепочку cars → clients → discount_cards (без цикла в схеме).
-- =============================================================
CREATE TABLE service_orders (
    order_id      SERIAL        PRIMARY KEY,
    car_id        INT           NOT NULL
        REFERENCES cars(car_id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    worker_id     INT           NOT NULL
        REFERENCES workers(worker_id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    reason        VARCHAR(40)   NOT NULL,              -- Reason
    service_date  TIMESTAMP     NOT NULL DEFAULT NOW(),-- ServiceDate
    defects       VARCHAR(40),                         -- Defects
    account_no    VARCHAR(20)   UNIQUE,                -- AccountNo
    total_cost    NUMERIC(12,2) NOT NULL DEFAULT 0
        CHECK (total_cost >= 0),                       -- Cost (итого со скидкой)
    payment_state BOOLEAN       NOT NULL DEFAULT FALSE,-- PaymentState
    created_at    TIMESTAMP     NOT NULL DEFAULT NOW()
);

COMMENT ON TABLE service_orders IS
    'Обращения в автосервис. Скидка определяется через cars→clients→discount_cards.';

-- =============================================================
-- 8. УСЛУГИ В ЗАКАЗЕ  (устраняет М:М: service_orders ↔ services)
--    Поля: ServiceQuantity (№21), ServicePrice (№22)
-- =============================================================
CREATE TABLE order_services (
    os_id       SERIAL        PRIMARY KEY,
    order_id    INT           NOT NULL
        REFERENCES service_orders(order_id)
        ON UPDATE CASCADE ON DELETE CASCADE,
    service_id  INT           NOT NULL
        REFERENCES services(service_id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    quantity    SMALLINT      NOT NULL DEFAULT 1 CHECK (quantity > 0),  -- ServiceQuantity
    unit_price  NUMERIC(12,2) NOT NULL CHECK (unit_price >= 0),         -- ServicePrice
    UNIQUE (order_id, service_id)
);

COMMENT ON TABLE order_services IS
    'Посредник М:М: заказ содержит несколько услуг; одна услуга — во многих заказах.';

-- =============================================================
-- 9. ЗАПЧАСТИ В ЗАКАЗЕ  (устраняет М:М: service_orders ↔ spare_parts)
-- =============================================================
CREATE TABLE order_spare_parts (
    osp_id        SERIAL        PRIMARY KEY,
    order_id      INT           NOT NULL
        REFERENCES service_orders(order_id)
        ON UPDATE CASCADE ON DELETE CASCADE,
    spare_part_id INT           NOT NULL
        REFERENCES spare_parts(spare_part_id)
        ON UPDATE CASCADE ON DELETE RESTRICT,
    quantity      SMALLINT      NOT NULL DEFAULT 1 CHECK (quantity > 0),
    unit_price    NUMERIC(12,2) NOT NULL CHECK (unit_price >= 0),
    UNIQUE (order_id, spare_part_id)
);

COMMENT ON TABLE order_spare_parts IS
    'Посредник М:М: заказ использует несколько запчастей; одна запчасть — во многих заказах.';

-- =============================================================
-- ИНДЕКСЫ
-- =============================================================
CREATE INDEX idx_clients_lastname   ON clients(last_name);
CREATE INDEX idx_cars_client        ON cars(client_id);
CREATE INDEX idx_cars_number        ON cars(car_number);
CREATE INDEX idx_disc_client        ON discount_cards(client_id);
CREATE INDEX idx_orders_car         ON service_orders(car_id);
CREATE INDEX idx_orders_worker      ON service_orders(worker_id);
CREATE INDEX idx_orders_date        ON service_orders(service_date);
CREATE INDEX idx_orders_payment     ON service_orders(payment_state);
CREATE INDEX idx_os_order           ON order_services(order_id);
CREATE INDEX idx_osp_order          ON order_spare_parts(order_id);
CREATE INDEX idx_workers_lastname   ON workers(last_name);
