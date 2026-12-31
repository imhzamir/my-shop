--liquibase formatted sql

--changeset myshop:014-longer-category-codes
alter table category alter column code set data type varchar(12);
--rollback alter table category alter column code set data type varchar(5);
