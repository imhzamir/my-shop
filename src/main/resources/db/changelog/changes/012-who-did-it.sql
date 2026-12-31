--liquibase formatted sql

--changeset myshop:012-who-did-it
-- User names; empty for everything recorded before this change.
alter table purchase add column entered_by varchar(30);
alter table purchase add column cancelled_by varchar(30);
alter table sale add column cancelled_by varchar(30);
alter table customer_entry add column cancelled_by varchar(30);
alter table stock_movement add column entered_by varchar(30);
--rollback alter table stock_movement drop column entered_by;
--rollback alter table customer_entry drop column cancelled_by;
--rollback alter table sale drop column cancelled_by;
--rollback alter table purchase drop column cancelled_by;
--rollback alter table purchase drop column entered_by;

--changeset myshop:012-expenses-are-cancelled-not-deleted
alter table expense add column entered_by varchar(30);
alter table expense add column cancelled_by varchar(30);
alter table expense add column voided boolean default false not null;
--rollback delete from expense where voided;
--rollback alter table expense drop column voided;
--rollback alter table expense drop column cancelled_by;
--rollback alter table expense drop column entered_by;
