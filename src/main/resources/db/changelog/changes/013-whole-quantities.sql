--liquibase formatted sql

--changeset myshop:013-whole-quantities
--preconditions onFail:HALT onFailMessage:"Some saved quantities are not whole numbers. Correct them first, so that nothing is rounded without you knowing."
--precondition-sql-check expectedResult:0 select (select count(*) from product where stock_qty <> floor(stock_qty)) + (select count(*) from product where reorder_level <> floor(reorder_level)) + (select count(*) from batch where received_qty <> floor(received_qty)) + (select count(*) from batch where stock_qty <> floor(stock_qty)) + (select count(*) from purchase_item where quantity <> floor(quantity)) + (select count(*) from sale_item where quantity <> floor(quantity)) + (select count(*) from sale_item_batch where quantity <> floor(quantity)) + (select count(*) from stock_movement where quantity <> floor(quantity)) + (select count(*) from stock_movement where balance <> floor(balance))
alter table product alter column stock_qty set data type numeric(14, 0);
alter table product alter column reorder_level set data type numeric(14, 0);
alter table batch alter column received_qty set data type numeric(14, 0);
alter table batch alter column stock_qty set data type numeric(14, 0);
alter table purchase_item alter column quantity set data type numeric(14, 0);
alter table sale_item alter column quantity set data type numeric(14, 0);
alter table sale_item_batch alter column quantity set data type numeric(14, 0);
alter table stock_movement alter column quantity set data type numeric(14, 0);
alter table stock_movement alter column balance set data type numeric(14, 0);
--rollback alter table product alter column stock_qty set data type numeric(14, 3);
--rollback alter table product alter column reorder_level set data type numeric(14, 3);
--rollback alter table batch alter column received_qty set data type numeric(14, 3);
--rollback alter table batch alter column stock_qty set data type numeric(14, 3);
--rollback alter table purchase_item alter column quantity set data type numeric(14, 3);
--rollback alter table sale_item alter column quantity set data type numeric(14, 3);
--rollback alter table sale_item_batch alter column quantity set data type numeric(14, 3);
--rollback alter table stock_movement alter column quantity set data type numeric(14, 3);
--rollback alter table stock_movement alter column balance set data type numeric(14, 3);
