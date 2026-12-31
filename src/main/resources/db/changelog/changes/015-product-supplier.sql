--liquibase formatted sql

--changeset myshop:015-product-supplier
alter table supplier add column code varchar(4);
alter table supplier add constraint uq_supplier_code unique (code);
alter table product add column supplier_id bigint;
alter table product add constraint fk_product_supplier foreign key (supplier_id) references supplier (id);
create index ix_product_supplier on product (supplier_id);
--rollback alter table product drop constraint fk_product_supplier;
--rollback alter table product drop column supplier_id;
--rollback alter table supplier drop constraint uq_supplier_code;
--rollback alter table supplier drop column code;
