-- =====================================================================
--  Единый установщик базы данных «Автосервис» (ЛР1 – ЛР7)
--
--  Запуск от суперпользователя postgres на пустой или существующей БД:
--    psql -h 127.0.0.1 -p 5432 -U postgres -d autoservices_db ^
--      -v demo=1 ^
--      -v auth_db_password="..." ^
--      -v admin_db_password="..." ^
--      -v operator_db_password="..." ^
--      -v reader_db_password="..." ^
--      -v admin_app_password="..." ^
--      -v operator_app_password="..." ^
--      -v reader_app_password="..." ^
--      -f database/install.sql
-- =====================================================================
\set ON_ERROR_STOP on

-- ЛР1: Схема данных (3НФ, 9 таблиц + индексы) — создаётся только на пустой БД
SELECT to_regclass('public.clients') IS NULL AS new_schema \gset
\if :new_schema
BEGIN;
\ir 01_schema.sql
COMMIT;
\endif

-- ЛР2: Все 5 триггеров + таблица payment_audit
\ir 02_triggers.sql

-- ЛР3: Функции (2) и хранимые процедуры (4)
\ir 03_procedures.sql

-- ЛР4: Все 7 представлений
\ir 05_views.sql

-- ЛР5: Аудит DDL, аудит DML и публикация для логической репликации
\ir 06_audit_ddl.sql
\ir 07_audit_dml.sql
\ir 08_replication.sql

-- Демо-данные и транзакционные сценарии SAVEPOINT ЛР3 (при -v demo=1)
\if :{?demo}
\ir 09_seed_data.sql
\ir 04_transactions_demo.sql
\endif

-- ЛР7: Роли БД (as_auth/as_admin/as_operator/as_reader), GRANT/REVOKE, bcrypt, политика паролей и регистрация
\ir install_lab6_7_security.sql
