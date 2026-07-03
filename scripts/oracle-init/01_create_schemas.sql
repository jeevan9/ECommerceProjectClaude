-- ============================================================
-- Oracle XE Initialization Script
-- Creates dedicated schemas (users) for each microservice
-- Password: same as schema name + "_pwd" suffix
--
-- NOTE: RESOURCE role already includes CREATE TABLE, CREATE SEQUENCE.
--       CREATE INDEX is NOT a valid Oracle system privilege — index
--       creation on owned tables is implicit with CREATE TABLE.
-- ============================================================

-- USER SERVICE schema
CREATE USER user_service IDENTIFIED BY user_service_pwd
  DEFAULT TABLESPACE USERS
  TEMPORARY TABLESPACE TEMP
  QUOTA UNLIMITED ON USERS;

GRANT CONNECT, RESOURCE, CREATE VIEW TO user_service;

-- PRODUCT SERVICE schema
CREATE USER product_service IDENTIFIED BY product_service_pwd
  DEFAULT TABLESPACE USERS
  TEMPORARY TABLESPACE TEMP
  QUOTA UNLIMITED ON USERS;

GRANT CONNECT, RESOURCE, CREATE VIEW TO product_service;

-- CART SERVICE schema
CREATE USER cart_service IDENTIFIED BY cart_service_pwd
  DEFAULT TABLESPACE USERS
  TEMPORARY TABLESPACE TEMP
  QUOTA UNLIMITED ON USERS;

GRANT CONNECT, RESOURCE, CREATE VIEW TO cart_service;

-- ORDER SERVICE schema
CREATE USER order_service IDENTIFIED BY order_service_pwd
  DEFAULT TABLESPACE USERS
  TEMPORARY TABLESPACE TEMP
  QUOTA UNLIMITED ON USERS;

GRANT CONNECT, RESOURCE, CREATE VIEW TO order_service;

-- INVENTORY SERVICE schema
CREATE USER inventory_service IDENTIFIED BY inventory_service_pwd
  DEFAULT TABLESPACE USERS
  TEMPORARY TABLESPACE TEMP
  QUOTA UNLIMITED ON USERS;

GRANT CONNECT, RESOURCE, CREATE VIEW TO inventory_service;

-- PAYMENT SERVICE schema
CREATE USER payment_service IDENTIFIED BY payment_service_pwd
  DEFAULT TABLESPACE USERS
  TEMPORARY TABLESPACE TEMP
  QUOTA UNLIMITED ON USERS;

GRANT CONNECT, RESOURCE, CREATE VIEW TO payment_service;

-- NOTIFICATION SERVICE schema
CREATE USER notification_service IDENTIFIED BY notification_service_pwd
  DEFAULT TABLESPACE USERS
  TEMPORARY TABLESPACE TEMP
  QUOTA UNLIMITED ON USERS;

GRANT CONNECT, RESOURCE, CREATE VIEW TO notification_service;

COMMIT;
