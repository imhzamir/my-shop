--liquibase formatted sql

--changeset myshop:011-purchases-are-paid-in-full
alter table purchase drop constraint ck_purchase_paid;
alter table purchase drop column paid_amount;
--rollback alter table purchase add column paid_amount numeric(16, 2) default 0 not null;
--rollback update purchase set paid_amount = total;
--rollback alter table purchase add constraint ck_purchase_paid check (paid_amount >= 0 and paid_amount <= total and (paid_amount = total or supplier_id is not null));

--changeset myshop:011-drop-supplier-entry
--preconditions onFail:MARK_RAN
--precondition-sql-check expectedResult:0 select count(*) from supplier_entry
--comment Kept, unused, where dues or payments were recorded, so that nothing entered is ever deleted.
drop table supplier_entry;
--rollback empty
