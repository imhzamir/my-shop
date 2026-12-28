--liquibase formatted sql

--changeset myshop:008-pricing
create table pricing (
    id             bigint primary key,
    fixed_cost     numeric(14, 2) not null,
    profit_percent numeric(6, 2)  not null,
    constraint ck_pricing_one_row check (id = 1),
    constraint ck_pricing_values check (fixed_cost >= 0 and profit_percent >= 0)
);
insert into pricing (id, fixed_cost, profit_percent) values (1, 0, 30);
-- unit_cost is the full cost price; fixed_cost is the part of it that was added to the buying price.
alter table batch add column fixed_cost numeric(14, 2) default 0 not null;
-- Empty means the shop's usual profit.
alter table product add column profit_percent numeric(6, 2);
alter table product add constraint ck_product_profit check (profit_percent >= 0);
--rollback alter table product drop constraint ck_product_profit;
--rollback alter table product drop column profit_percent;
--rollback alter table batch drop column fixed_cost;
--rollback drop table pricing;
