-- =====================================================================
--  Лабораторные работы 6–7: Роли БД, права доступа, bcrypt и политика паролей
--  База данных: autoservices_db («Автосервис»)
--
--  Запуск через psql с обязательной передачей паролей через переменные:
--    psql -h 127.0.0.1 -p 5432 -U postgres -d autoservices_db ^
--      -v auth_db_password="..." ^
--      -v admin_db_password="..." ^
--      -v operator_db_password="..." ^
--      -v reader_db_password="..." ^
--      -v admin_app_password="..." ^
--      -v operator_app_password="..." ^
--      -v reader_app_password="..." ^
--      -f database/install_lab6_7_security.sql
-- =====================================================================
\set ON_ERROR_STOP on
BEGIN;

-- 1. Расширение pgcrypto для bcrypt-хэширования паролей
CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- 2. Гарантируем работу триггера списания остатков при INSERT и UPDATE
--    и делаем бизнес-триггеры SECURITY DEFINER, чтобы роль as_operator могла
--    оформлять заказы без прямых прав UPDATE на spare_parts и INSERT на payment_audit.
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

DO $$
DECLARE fn regprocedure;
BEGIN
    FOR fn IN
        SELECT p.oid::regprocedure
        FROM pg_proc p
        JOIN pg_namespace n ON n.oid = p.pronamespace
        WHERE n.nspname = 'public'
          AND p.proname IN (
              'trg_recalc_total_cost',
              'trg_return_stock',
              'trg_return_spare_stock',
              'trg_log_payment',
              'trg_log_payment_change',
              'trg_mark_regular',
              'trg_mark_regular_client',
              'trg_recalc_on_discount_change'
          )
    LOOP
        EXECUTE format('ALTER FUNCTION %s SECURITY DEFINER SET search_path = public, pg_catalog', fn);
    END LOOP;
END;
$$;

-- 3. Обновляем DEFAULT для actor_role в audit.*, чтобы фиксировался логин из приложения (app.username)
ALTER TABLE audit.dml_log
    ALTER COLUMN actor_role SET DEFAULT
        coalesce(nullif(current_setting('app.username', true), ''),
                 nullif(current_setting('role'), 'none'),
                 session_user::text);

ALTER TABLE audit.ddl_log
    ALTER COLUMN actor_role SET DEFAULT
        coalesce(nullif(current_setting('app.username', true), ''),
                 nullif(current_setting('role'), 'none'),
                 session_user::text);

-- 4. Роли PostgreSQL (разграничение доступа на уровне СУБД)
--    Передаём psql-переменные в параметры транзакции, т.к. :'var' не подставляется внутри $$.
SELECT
    set_config('install.auth_db_password',     :'auth_db_password',     true),
    set_config('install.admin_db_password',    :'admin_db_password',    true),
    set_config('install.operator_db_password', :'operator_db_password', true),
    set_config('install.reader_db_password',   :'reader_db_password',   true);

DO $$
DECLARE
    v_auth_pw     TEXT := NULLIF(current_setting('install.auth_db_password', true), '');
    v_admin_pw    TEXT := NULLIF(current_setting('install.admin_db_password', true), '');
    v_operator_pw TEXT := NULLIF(current_setting('install.operator_db_password', true), '');
    v_reader_pw   TEXT := NULLIF(current_setting('install.reader_db_password', true), '');
BEGIN
    IF v_auth_pw IS NULL OR v_admin_pw IS NULL OR v_operator_pw IS NULL OR v_reader_pw IS NULL THEN
        RAISE EXCEPTION 'Не заданы обязательные переменные psql: auth_db_password, admin_db_password, operator_db_password, reader_db_password';
    END IF;

    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'as_auth') THEN
        EXECUTE format('CREATE ROLE as_auth LOGIN NOINHERIT PASSWORD %L CONNECTION LIMIT 20', v_auth_pw);
    ELSE
        EXECUTE format('ALTER ROLE as_auth WITH LOGIN NOINHERIT PASSWORD %L CONNECTION LIMIT 20', v_auth_pw);
    END IF;

    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'as_admin') THEN
        EXECUTE format('CREATE ROLE as_admin LOGIN NOINHERIT PASSWORD %L CONNECTION LIMIT 15', v_admin_pw);
    ELSE
        EXECUTE format('ALTER ROLE as_admin WITH LOGIN NOINHERIT PASSWORD %L CONNECTION LIMIT 15', v_admin_pw);
    END IF;

    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'as_operator') THEN
        EXECUTE format('CREATE ROLE as_operator LOGIN NOINHERIT PASSWORD %L CONNECTION LIMIT 15', v_operator_pw);
    ELSE
        EXECUTE format('ALTER ROLE as_operator WITH LOGIN NOINHERIT PASSWORD %L CONNECTION LIMIT 15', v_operator_pw);
    END IF;

    IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'as_reader') THEN
        EXECUTE format('CREATE ROLE as_reader LOGIN NOINHERIT PASSWORD %L CONNECTION LIMIT 20', v_reader_pw);
    ELSE
        EXECUTE format('ALTER ROLE as_reader WITH LOGIN NOINHERIT PASSWORD %L CONNECTION LIMIT 20', v_reader_pw);
    END IF;

    EXECUTE format('GRANT CONNECT ON DATABASE %I TO as_auth, as_admin, as_operator, as_reader', current_database());
END;
$$;

-- Сбрасываем лишние права у PUBLIC на рабочие таблицы и процедуры
REVOKE ALL ON SCHEMA public FROM as_auth;
GRANT USAGE ON SCHEMA public TO as_admin, as_operator, as_reader;
GRANT CREATE ON SCHEMA public TO as_admin;

REVOKE ALL PRIVILEGES ON
    public.clients, public.discount_cards, public.cars, public.workers,
    public.services, public.spare_parts, public.service_orders,
    public.order_services, public.order_spare_parts, public.payment_audit
FROM PUBLIC, as_auth, as_operator, as_reader;

-- Администратор: полный доступ ко всем таблицам, представлениям, процедурам, аудиту и мониторингу
GRANT SELECT, INSERT, UPDATE, DELETE, TRUNCATE, REFERENCES, TRIGGER ON
    public.clients, public.discount_cards, public.cars, public.workers,
    public.services, public.spare_parts, public.service_orders,
    public.order_services, public.order_spare_parts, public.payment_audit
TO as_admin;

GRANT USAGE, SELECT, UPDATE ON ALL SEQUENCES IN SCHEMA public TO as_admin;

GRANT USAGE ON SCHEMA audit TO as_admin;
GRANT SELECT ON audit.ddl_log, audit.dml_log TO as_admin;
GRANT SELECT ON ALL SEQUENCES IN SCHEMA audit TO as_admin;
GRANT pg_monitor TO as_admin WITH INHERIT TRUE;

-- Оператор: рабочие таблицы заказов/клиентов/авто/карт + чтение справочников + вызов процедур
GRANT SELECT, INSERT, UPDATE ON
    public.clients, public.discount_cards, public.cars,
    public.service_orders, public.order_services, public.order_spare_parts
TO as_operator;
GRANT DELETE ON public.order_services, public.order_spare_parts TO as_operator;
GRANT SELECT ON public.workers, public.services, public.spare_parts, public.payment_audit TO as_operator;
GRANT USAGE, SELECT ON ALL SEQUENCES IN SCHEMA public TO as_operator;

-- Пользователь (только чтение): исключительно SELECT
GRANT SELECT ON
    public.clients, public.discount_cards, public.cars, public.workers,
    public.services, public.spare_parts, public.service_orders,
    public.order_services, public.order_spare_parts, public.payment_audit
TO as_reader;

-- Представления ЛР4: чтение всем рабочим ролям
GRANT SELECT ON
    public.v_orders_full,
    public.v_order_services_detail,
    public.v_order_parts_detail,
    public.v_worker_stats,
    public.v_unpaid_orders,
    public.v_car_ledger_history,
    public.v_clients_with_cards
TO as_admin, as_operator, as_reader;

-- Хранимые процедуры и функции ЛР3
REVOKE EXECUTE ON PROCEDURE
    public.sp_create_order(INT, INT, VARCHAR, VARCHAR),
    public.sp_add_service_to_order(INT, INT, SMALLINT, NUMERIC),
    public.sp_add_part_to_order(INT, INT, SMALLINT, NUMERIC),
    public.sp_close_order(INT, VARCHAR)
FROM PUBLIC, as_auth, as_reader;

GRANT EXECUTE ON PROCEDURE
    public.sp_create_order(INT, INT, VARCHAR, VARCHAR),
    public.sp_add_service_to_order(INT, INT, SMALLINT, NUMERIC),
    public.sp_add_part_to_order(INT, INT, SMALLINT, NUMERIC),
    public.sp_close_order(INT, VARCHAR)
TO as_admin, as_operator;

GRANT EXECUTE ON FUNCTION
    public.fn_client_fullname(INT),
    public.fn_worker_fullname(INT)
TO as_admin, as_operator, as_reader;

-- 5. Схема app_security: учётные записи, парольная политика и bcrypt
CREATE SCHEMA IF NOT EXISTS app_security;
REVOKE ALL ON SCHEMA app_security FROM PUBLIC;
GRANT USAGE ON SCHEMA app_security TO as_auth, as_admin, as_operator, as_reader;

CREATE TABLE IF NOT EXISTS app_security.users (
    user_id       SERIAL       PRIMARY KEY,
    username      VARCHAR(50)  NOT NULL UNIQUE,
    password_hash TEXT         NOT NULL
        CHECK (password_hash ~ '^\$2[aby]\$[0-9]{2}\$[./A-Za-z0-9]{53}$'),
    profile       VARCHAR(20)  NOT NULL
        CHECK (profile IN ('ADMIN', 'OPERATOR', 'READER')),
    db_role       VARCHAR(30)  NOT NULL,
    full_name     VARCHAR(100) NOT NULL,
    is_active     BOOLEAN      NOT NULL DEFAULT TRUE,
    is_protected  BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    last_login    TIMESTAMPTZ
);

REVOKE ALL ON app_security.users FROM PUBLIC, as_auth, as_operator, as_reader;
GRANT SELECT (user_id, username, profile, db_role, full_name, is_active, is_protected, created_at, last_login)
    ON app_security.users TO as_admin;

-- Парольная политика (12..64 символов, без пробелов, A-Z, a-z, 0-9, спецсимвол)
CREATE OR REPLACE FUNCTION app_security.check_password_policy(p_password TEXT)
RETURNS BOOLEAN LANGUAGE plpgsql IMMUTABLE AS $$
BEGIN
    IF p_password IS NULL OR length(p_password) < 12 OR length(p_password) > 64 THEN
        RAISE EXCEPTION USING ERRCODE = '22023',
            MESSAGE = 'Пароль должен содержать от 12 до 64 символов';
    END IF;
    IF p_password ~ '\s' THEN
        RAISE EXCEPTION USING ERRCODE = '22023',
            MESSAGE = 'Пароль не должен содержать пробелы';
    END IF;
    IF p_password !~ '[A-Z]' THEN
        RAISE EXCEPTION USING ERRCODE = '22023',
            MESSAGE = 'Пароль должен содержать минимум одну заглавную латинскую букву (A-Z)';
    END IF;
    IF p_password !~ '[a-z]' THEN
        RAISE EXCEPTION USING ERRCODE = '22023',
            MESSAGE = 'Пароль должен содержать минимум одну строчную латинскую букву (a-z)';
    END IF;
    IF p_password !~ '[0-9]' THEN
        RAISE EXCEPTION USING ERRCODE = '22023',
            MESSAGE = 'Пароль должен содержать минимум одну цифру (0-9)';
    END IF;
    IF p_password !~ '[!@#$%^&*()\-_+=]' THEN
        RAISE EXCEPTION USING ERRCODE = '22023',
            MESSAGE = 'Пароль должен содержать спецсимвол (!@#$%^&*()-_+=)';
    END IF;
    RETURN TRUE;
END;
$$;

-- Аутентификация (доступна только роли as_auth)
CREATE OR REPLACE FUNCTION app_security.verify_login(p_username TEXT, p_password TEXT)
RETURNS TABLE (
    user_id   INT,
    username  VARCHAR,
    profile   VARCHAR,
    db_role   VARCHAR,
    full_name VARCHAR
) LANGUAGE plpgsql SECURITY DEFINER SET search_path = app_security, public, pg_catalog AS $$
BEGIN
    RETURN QUERY
    UPDATE app_security.users u
       SET last_login = NOW()
     WHERE u.username = p_username
       AND u.is_active = TRUE
       AND u.password_hash = crypt(p_password, u.password_hash)
    RETURNING u.user_id, u.username, u.profile, u.db_role, u.full_name;
END;
$$;
REVOKE ALL ON FUNCTION app_security.verify_login(TEXT, TEXT) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION app_security.verify_login(TEXT, TEXT) TO as_auth;

-- Самостоятельная регистрация нового пользователя (только профиль READER / роль as_reader)
CREATE OR REPLACE FUNCTION app_security.register_self(
    p_username  TEXT,
    p_password  TEXT,
    p_full_name TEXT
) RETURNS TABLE (
    user_id   INT,
    username  VARCHAR,
    profile   VARCHAR,
    db_role   VARCHAR,
    full_name VARCHAR
) LANGUAGE plpgsql SECURITY DEFINER SET search_path = app_security, public, pg_catalog AS $$
BEGIN
    IF p_username IS NULL OR p_username !~ '^[a-z][a-z0-9_]{2,31}$'
       OR left(p_username, 3) = 'pg_' OR left(p_username, 3) = 'as_' THEN
        RAISE EXCEPTION USING ERRCODE = '22023',
            MESSAGE = 'Логин: от 3 до 32 символов (латиница в нижнем регистре, цифры, _), начинается с буквы';
    END IF;

    PERFORM app_security.check_password_policy(p_password);

    RETURN QUERY
    INSERT INTO app_security.users(username, password_hash, profile, db_role, full_name, is_active, is_protected, last_login)
    VALUES (
        p_username,
        crypt(p_password, gen_salt('bf', 12)),
        'READER',
        'as_reader',
        COALESCE(NULLIF(trim(p_full_name), ''), p_username),
        TRUE,
        FALSE,
        NOW()
    )
    RETURNING users.user_id, users.username, users.profile, users.db_role, users.full_name;
END;
$$;
REVOKE ALL ON FUNCTION app_security.register_self(TEXT, TEXT, TEXT) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION app_security.register_self(TEXT, TEXT, TEXT) TO as_auth;

-- Смена собственного пароля (доступна всем авторизованным ролям)
CREATE OR REPLACE FUNCTION app_security.change_own_password(
    p_username     TEXT,
    p_old_password TEXT,
    p_new_password TEXT
) RETURNS BOOLEAN LANGUAGE plpgsql SECURITY DEFINER SET search_path = app_security, public, pg_catalog AS $$
BEGIN
    IF p_username IS DISTINCT FROM current_setting('app.username', true) THEN
        RAISE EXCEPTION USING ERRCODE = '42501', MESSAGE = 'Можно менять только собственный пароль';
    END IF;

    PERFORM app_security.check_password_policy(p_new_password);

    UPDATE app_security.users
       SET password_hash = crypt(p_new_password, gen_salt('bf', 12))
     WHERE username = p_username
       AND is_active = TRUE
       AND password_hash = crypt(p_old_password, password_hash);

    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = '28000', MESSAGE = 'Текущий пароль указан неверно';
    END IF;

    RETURN TRUE;
END;
$$;
REVOKE ALL ON FUNCTION app_security.change_own_password(TEXT, TEXT, TEXT) FROM PUBLIC;
GRANT EXECUTE ON FUNCTION app_security.change_own_password(TEXT, TEXT, TEXT) TO as_admin, as_operator, as_reader;

-- Создание пользователя (только as_admin)
CREATE OR REPLACE FUNCTION app_security.create_user(
    p_username  TEXT,
    p_password  TEXT,
    p_profile   TEXT,
    p_full_name TEXT
) RETURNS INT LANGUAGE plpgsql SECURITY DEFINER SET search_path = app_security, public, pg_catalog AS $$
DECLARE
    v_db_role TEXT;
    v_id      INT;
BEGIN
    IF p_username IS NULL OR p_username !~ '^[a-z][a-z0-9_]{2,31}$' THEN
        RAISE EXCEPTION USING ERRCODE = '22023',
            MESSAGE = 'Логин: от 3 до 32 символов (латиница в нижнем регистре, цифры, _), начинается с буквы';
    END IF;

    PERFORM app_security.check_password_policy(p_password);

    v_db_role := CASE p_profile
        WHEN 'ADMIN'    THEN 'as_admin'
        WHEN 'OPERATOR' THEN 'as_operator'
        WHEN 'READER'   THEN 'as_reader'
        ELSE NULL
    END;
    IF v_db_role IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = '22023', MESSAGE = 'Недопустимый профиль пользователя';
    END IF;

    INSERT INTO app_security.users(username, password_hash, profile, db_role, full_name)
    VALUES (
        p_username,
        crypt(p_password, gen_salt('bf', 12)),
        p_profile,
        v_db_role,
        COALESCE(NULLIF(trim(p_full_name), ''), p_username)
    )
    RETURNING user_id INTO v_id;

    RETURN v_id;
END;
$$;

-- Обновление пользователя (только as_admin)
CREATE OR REPLACE FUNCTION app_security.update_user(
    p_user_id   INT,
    p_profile   TEXT,
    p_full_name TEXT,
    p_is_active BOOLEAN,
    p_password  TEXT DEFAULT NULL
) RETURNS VOID LANGUAGE plpgsql SECURITY DEFINER SET search_path = app_security, public, pg_catalog AS $$
DECLARE
    v_existing app_security.users%ROWTYPE;
    v_db_role  TEXT;
BEGIN
    SELECT * INTO v_existing FROM app_security.users WHERE user_id = p_user_id;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'P0002', MESSAGE = 'Пользователь не найден';
    END IF;

    IF v_existing.is_protected AND (p_profile <> v_existing.profile OR p_is_active = FALSE) THEN
        RAISE EXCEPTION USING ERRCODE = '22023', MESSAGE = 'Нельзя менять роль или отключать базовую учётную запись';
    END IF;

    v_db_role := CASE p_profile
        WHEN 'ADMIN'    THEN 'as_admin'
        WHEN 'OPERATOR' THEN 'as_operator'
        WHEN 'READER'   THEN 'as_reader'
        ELSE NULL
    END;
    IF v_db_role IS NULL THEN
        RAISE EXCEPTION USING ERRCODE = '22023', MESSAGE = 'Недопустимый профиль пользователя';
    END IF;

    IF p_password IS NOT NULL AND p_password <> '' THEN
        PERFORM app_security.check_password_policy(p_password);
    END IF;

    UPDATE app_security.users
       SET profile       = p_profile,
           db_role       = v_db_role,
           full_name     = COALESCE(NULLIF(trim(p_full_name), ''), full_name),
           is_active     = p_is_active,
           password_hash = CASE
               WHEN p_password IS NOT NULL AND p_password <> '' THEN crypt(p_password, gen_salt('bf', 12))
               ELSE password_hash
           END
     WHERE user_id = p_user_id;
END;
$$;

-- Удаление пользователя (только as_admin)
CREATE OR REPLACE FUNCTION app_security.delete_user(p_user_id INT)
RETURNS VOID LANGUAGE plpgsql SECURITY DEFINER SET search_path = app_security, public, pg_catalog AS $$
DECLARE
    v_existing app_security.users%ROWTYPE;
BEGIN
    SELECT * INTO v_existing FROM app_security.users WHERE user_id = p_user_id;
    IF NOT FOUND THEN
        RAISE EXCEPTION USING ERRCODE = 'P0002', MESSAGE = 'Пользователь не найден';
    END IF;
    IF v_existing.is_protected OR v_existing.username = current_setting('app.username', true) THEN
        RAISE EXCEPTION USING ERRCODE = '22023', MESSAGE = 'Нельзя удалить базовую или текущую учётную запись';
    END IF;

    DELETE FROM app_security.users WHERE user_id = p_user_id;
END;
$$;

REVOKE ALL ON FUNCTION
    app_security.create_user(TEXT, TEXT, TEXT, TEXT),
    app_security.update_user(INT, TEXT, TEXT, BOOLEAN, TEXT),
    app_security.delete_user(INT)
FROM PUBLIC;

GRANT EXECUTE ON FUNCTION
    app_security.create_user(TEXT, TEXT, TEXT, TEXT),
    app_security.update_user(INT, TEXT, TEXT, BOOLEAN, TEXT),
    app_security.delete_user(INT)
TO as_admin;

-- 6. Начальные учётные записи (bcrypt cost=12, проверка парольной политики)
SELECT
    app_security.check_password_policy(:'admin_app_password'),
    app_security.check_password_policy(:'operator_app_password'),
    app_security.check_password_policy(:'reader_app_password');

INSERT INTO app_security.users(username, password_hash, profile, db_role, full_name, is_protected) VALUES
    ('admin',    crypt(:'admin_app_password',    gen_salt('bf', 12)), 'ADMIN',    'as_admin',    'Администратор автосервиса', TRUE),
    ('operator', crypt(:'operator_app_password', gen_salt('bf', 12)), 'OPERATOR', 'as_operator', 'Оператор приёмки заказов',  TRUE),
    ('reader',   crypt(:'reader_app_password',   gen_salt('bf', 12)), 'READER',   'as_reader',   'Бухгалтер (только чтение)', TRUE)
ON CONFLICT (username) DO NOTHING;

COMMIT;
