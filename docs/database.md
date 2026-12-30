# PostgreSQL model

```mermaid
erDiagram
 ROLES ||--o{ USERS : authorizes
 USERS ||--o{ REFRESH_TOKENS : owns
 USERS ||--o{ ACTIVITIES : performs
 USERS ||--o{ ORDERS : creates
 CATEGORIES ||--o{ PRODUCTS : groups
 WAREHOUSES ||--o{ INVENTORY : stores
 PRODUCTS ||--o{ INVENTORY : counted
 WAREHOUSES ||--o{ ORDERS : fulfills
 CUSTOMERS o|--o{ ORDERS : buys
 SUPPLIERS o|--o{ ORDERS : supplies
 ORDERS ||--|{ ORDER_ITEMS : contains
 PRODUCTS ||--o{ ORDER_ITEMS : references
 ORDERS ||--o| INVOICES : produces
 USERS ||--o{ TRANSFERS : creates
 WAREHOUSES ||--o{ TRANSFERS : source
 WAREHOUSES ||--o{ TRANSFERS : destination
 PRODUCTS ||--o{ TRANSFERS : transferred
 PRODUCTS ||--o{ STOCK_MOVEMENTS : changes
 WAREHOUSES ||--o{ STOCK_MOVEMENTS : records
 USERS ||--o{ STOCK_MOVEMENTS : performs
```

Flyway runs db/migration/V1__stockflow.sql on a fresh schema before Hibernate validates the mapped account. Add V2__description.sql and subsequent numbered migrations for changes. Preserve applied checksums. Inspect flyway_schema_history in psql.

- Primary keys are generated bigint IDs except roles.name and refresh_tokens.hash. Each user has one role FK. Token digests index their owner. Email and category names are unique after normalization.
- Products reference categories. Unique SKU and optional barcode prevent double catalog entries. Suppliers, customers and warehouses have unique codes per table.
- Purchase and sales share orders and order_items. A check separates sales and purchases, and order/product is unique. Indexes support status/date reporting and product history. A nullable customer indicates walk-in. A unique invoice FK and immutable JSONB snapshot preserve the printed document.
- Inventory uniquely pairs product and warehouse. The balances view fills absent pairs with zero. Quantity and minimum constraints prevent negative values. Transfers reference both locations and a unique request UUID.
- Stock movements index location, product and time. Polymorphic reference_type and reference_id identify the business operation. A unique posting key rejects repeats. A check reconciles previous and updated balances. Triggers reject updates and deletes on movements and invoices. Activities store action, resource and actor separately.
- Mutable tables record created_at and trigger-maintained updated_at. Event times are timestamptz. Business dates are calendar dates. Currency uses NUMERIC with two decimal places.

Reconcile after a lab in the isolated database. An empty result means each balance equals its net movements.

```sql
SELECT product_id, warehouse_id, quantity
FROM inventory i
WHERE quantity <> (SELECT coalesce(sum(updated-previous),0)
  FROM stock_movements m WHERE m.product_id=i.product_id
  AND m.warehouse_id=i.warehouse_id);
```
