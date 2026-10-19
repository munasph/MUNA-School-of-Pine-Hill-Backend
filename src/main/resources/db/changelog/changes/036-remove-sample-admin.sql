--liquibase formatted sql

--changeset school:036-remove-sample-admin
DELETE FROM admin_users WHERE lower(email) = 'admin@school.example';
