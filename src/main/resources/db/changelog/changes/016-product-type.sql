--liquibase formatted sql

--changeset myshop:016-product-type
-- The kind of product within its category, such as Jeans in Pant. Empty for products from before.
alter table product add column product_type varchar(60);
--rollback alter table product drop column product_type;
