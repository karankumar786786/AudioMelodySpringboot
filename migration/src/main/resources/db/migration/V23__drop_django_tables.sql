-- ==============================================================================
-- Flyway Database Migration: V23__drop_django_tables.sql
-- Django admin backend hat gaya (admin API ab coreEngine me). Django ki apni tables (auth_*, django_*)
-- ab koi nahi padhta. Inme koi app data nahi hai aur kisi app table ka foreign key inhe point nahi karta.
-- Production (Neon) pe ye tabhi chalana jab naya coreEngine deploy ho jaaye aur Django band ho.
-- ==============================================================================

DROP TABLE IF EXISTS
    auth_user_user_permissions,
    auth_user_groups,
    auth_group_permissions,
    auth_permission,
    auth_group,
    auth_user,
    django_admin_log,
    django_content_type,
    django_session,
    django_migrations
CASCADE;
