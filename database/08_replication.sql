-- =====================================================================
--  Лабораторная работа 5: Публикация логической репликации (autoservice_pub)
--  Журналы audit.* и схема app_security.* остаются локальными на источнике.
-- =====================================================================
\set ON_ERROR_STOP on
SELECT 'CREATE PUBLICATION autoservice_pub FOR TABLE public.clients, public.discount_cards, public.cars, public.workers, public.services, public.spare_parts, public.service_orders, public.order_services, public.order_spare_parts, public.payment_audit;'
WHERE NOT EXISTS (SELECT FROM pg_publication WHERE pubname = 'autoservice_pub')
\gexec
