create table roles(name varchar(16) primary key);
insert into roles values ('ADMIN'),('MANAGER'),('STAFF');
create table users(id bigserial primary key,name varchar(100) not null,email varchar(254) unique not null,password_hash varchar(100) not null,role varchar(16) not null references roles,active boolean not null default true,revision bigint not null default 0);
create table refresh_tokens(hash text primary key,user_id bigint not null references users,expires timestamptz not null);
create index token_owner on refresh_tokens(user_id);
create table categories(id bigserial primary key,name text unique not null,description text,active boolean not null);
create unique index category_name on categories(lower(name));
create table products(id bigserial primary key,name text not null,sku text unique not null,barcode text unique,description text,category_id bigint not null references categories,unit text not null,purchase_price numeric(16,2) not null check(purchase_price>=0),selling_price numeric(16,2) not null check(selling_price>=0),minimum int not null check(minimum>=0),active boolean not null);
create index category_items on products(category_id);
create sequence contact_code;
create table suppliers(id bigserial primary key,code text unique not null,name text not null,company text,contact text,email text,phone text,address text,city text,country text,active boolean not null);
create table customers(id bigserial primary key,code text unique not null,name text not null,email text,phone text,address text,city text,active boolean not null);
create table warehouses(id bigserial primary key,code text unique not null,name text not null,location text,address text,contact text,phone text,active boolean not null);
create table inventory(id bigserial primary key,product_id bigint not null references products,warehouse_id bigint not null references warehouses,quantity bigint not null default 0 check(quantity>=0),minimum_override int check(minimum_override>=0),unique(product_id,warehouse_id));
create sequence document_no;
create table orders(id bigserial primary key,number text unique not null,kind text not null check(kind in ('sales','purchases')),supplier_id bigint references suppliers,customer_id bigint references customers,warehouse_id bigint not null references warehouses,date date not null,expected date,status text not null check(status in ('DRAFT','CONFIRMED','CANCELLED','RECEIVED','COMPLETED')),subtotal numeric(26,2) not null,discount numeric(20,2) not null check(discount>=0),tax numeric(20,2) not null check(tax>=0),total numeric(26,2) not null check(total>=0),notes text,created_by bigint not null references users,check((kind='sales' and supplier_id is null and status<>'RECEIVED') or (kind='purchases' and supplier_id is not null and customer_id is null and status<>'COMPLETED')));
create index orders_report on orders(kind,status,date,warehouse_id);
create table order_items(id bigserial primary key,order_id bigint not null references orders,product_id bigint not null references products,quantity int not null check(quantity>0),price numeric(16,2) not null check(price>=0),line_total numeric(26,2) generated always as (quantity*price) stored,unique(order_id,product_id));
create index product_history on order_items(product_id);
create table invoices(id bigserial primary key,number text not null unique,order_id bigint unique not null references orders,snapshot jsonb not null,created_at timestamptz default now());
create table transfers(id bigserial primary key,number text unique not null,request_id uuid unique not null,warehouse_id bigint not null references warehouses,destination_id bigint not null references warehouses,product_id bigint not null references products,quantity int not null check(quantity>0),reason text not null,created_by bigint not null references users,status text default 'COMPLETED',created_at timestamptz default now(),check(warehouse_id<>destination_id));
create table stock_movements(id bigserial primary key,product_id bigint not null references products,warehouse_id bigint not null references warehouses,type text not null check(type in ('SALE_OUT','PURCHASE_IN','TRANSFER_IN','TRANSFER_OUT','OPENING_BALANCE','MANUAL_IN','MANUAL_OUT')),quantity int not null check(quantity>0),previous bigint not null,updated bigint not null check(updated>=0),reference_type text not null,reference_id bigint not null,reason text,performed_by bigint not null references users,created_at timestamptz default now(),unique(reference_type,reference_id,product_id,type),check(updated=previous+case when type like '%OUT' then -quantity else quantity end));
create index movement_history on stock_movements(warehouse_id,product_id,created_at);
create table activities(id bigserial primary key,user_id bigint not null references users,action text not null,resource text not null,resource_id bigint not null,description text not null,created_at timestamptz default now());
create function immutable_log() returns trigger language plpgsql as $$ begin raise exception 'Append only'; end $$;
create trigger immutable before update or delete on stock_movements for each row execute function immutable_log();
create trigger immutable before update or delete on invoices for each row execute function immutable_log();
create function touch() returns trigger language plpgsql as $$ begin new.updated_at=clock_timestamp();return new; end $$;
do $$ declare t text; begin
foreach t in array array['users','categories','products','suppliers','customers','warehouses','inventory','orders'] loop
execute format('alter table %I add created_at timestamptz not null default now(),add updated_at timestamptz not null default now()',t);
execute format('create trigger touch before update on %I for each row execute function touch()',t);
end loop;end $$;
create view balances as
select p.id product_id,p.name product,p.sku,p.category_id,w.id warehouse_id,w.name warehouse,
coalesce(i.quantity,0) quantity,coalesce(i.minimum_override,p.minimum) minimum,
coalesce(i.quantity,0)*p.purchase_price valuation,i.updated_at,
case when coalesce(i.quantity,0)=0 then 'OUT_OF_STOCK' when i.quantity<=coalesce(i.minimum_override,p.minimum) then 'LOW_STOCK' else 'IN_STOCK' end status
from products p cross join warehouses w left join inventory i on i.product_id=p.id and i.warehouse_id=w.id
where (p.active and w.active) or i.quantity>0;
