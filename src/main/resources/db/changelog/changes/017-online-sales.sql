--liquibase formatted sql

--changeset myshop:017-online-sales
-- Every sale from before this change was made in the store.
alter table sale add column channel varchar(10) default 'STORE' not null;
alter table sale add column status varchar(10);
alter table sale add column source varchar(30);
alter table sale add column address varchar(250);
alter table sale add column delivery_charge numeric(14, 2) default 0 not null;
alter table sale add column courier varchar(60);
alter table sale add column tracking_number varchar(60);
alter table sale add column sent_on date;
-- Empty until the parcel is settled or comes back.
alter table sale add column courier_cost numeric(14, 2);
alter table sale add column money_received_on date;
alter table sale add column money_received_by varchar(30);
alter table sale add constraint ck_sale_channel check (channel = 'STORE' and status is null or channel = 'ONLINE' and status is not null);
-- paid_amount of an online sale is the advance. The courier brings the rest, so it is nobody's due.
alter table sale drop constraint ck_sale_paid;
alter table sale add constraint ck_sale_paid check (paid_amount >= 0 and paid_amount <= total + delivery_charge
    and (channel = 'ONLINE' or paid_amount = total or customer_id is not null));
create index ix_sale_status on sale (status);
--rollback drop index ix_sale_status;
--rollback alter table sale drop constraint ck_sale_paid;
--rollback alter table sale drop constraint ck_sale_channel;
--rollback alter table sale drop column money_received_by;
--rollback alter table sale drop column money_received_on;
--rollback alter table sale drop column courier_cost;
--rollback alter table sale drop column sent_on;
--rollback alter table sale drop column tracking_number;
--rollback alter table sale drop column courier;
--rollback alter table sale drop column delivery_charge;
--rollback alter table sale drop column address;
--rollback alter table sale drop column source;
--rollback alter table sale drop column status;
--rollback alter table sale drop column channel;
--rollback alter table sale add constraint ck_sale_paid check (paid_amount >= 0 and (paid_amount >= total or customer_id is not null));
