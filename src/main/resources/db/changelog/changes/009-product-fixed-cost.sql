--liquibase formatted sql

--changeset myshop:009-product-fixed-cost
-- Empty means the shop's usual fixed cost.
alter table product add column fixed_cost numeric(14, 2);
alter table product add constraint ck_product_fixed_cost check (fixed_cost >= 0);
--rollback alter table product drop constraint ck_product_fixed_cost;
--rollback alter table product drop column fixed_cost;
