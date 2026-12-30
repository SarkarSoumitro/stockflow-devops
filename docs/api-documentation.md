# API reference

All paths below start at /api/v1. Use JSON bodies, Authorization with a Bearer access token, and X-StockFlow: 1 for login, refresh and logout. The browser sends the cookie on same-origin requests. See [permissions](authentication.md).

| Method and route | Contract |
|---|---|
| GET /health | Minimal status with database check |
| POST /auth/login | email and password → accessToken, user and refresh cookie |
| POST /auth/refresh, /auth/logout | Rotate or revoke cookie |
| GET, PUT /auth/me | Read account or send name with optional currentPassword and password |
| GET, POST /users and GET, PUT /users/{id} | name, email, role, active. Supply password on creation |
| GET, POST /products, /categories, /suppliers, /customers, /warehouses | List or create |
| GET, PUT /{catalog}/{id} | Read detail or replace editable fields |
| DELETE /products/{id}, /categories/{id} | Remove only when unreferenced |
| GET, POST /sales, /purchases | List or create a draft |
| GET, PUT /sales/{id}, /purchases/{id} | Detail with items or replace draft |
| POST /{sales or purchases}/{id}/confirm or /cancel | No body. Transition a document |
| POST /sales/{id}/complete, /purchases/{id}/receive | Post the whole document |
| GET /inventory | Current balances. status=alerts combines low and empty |
| PUT /inventory/minimum | product_id, warehouse_id and minimum_override or null to reset |
| POST /adjustments | product_id, warehouse_id, quantity, type and reason |
| GET, POST /transfers | List or send product_id, warehouse_id, destination_id, quantity, reason, request_id (UUID) |
| GET /stock-movements, /activities, /invoices | List. Append /{id} for detail, also supported for transfers |
| GET /dashboard | Totals, trend, top, locations, mix, movement and recent records |
| GET /reports/{report} | daily, monthly, sales, purchases, inventory, low, out, warehouse, movements, top, supplier, customer, valuation |

List response example: `{"items":[],"total":0}`. Supply zero-based page, size (1–200), q, sort (result column), direction (asc or desc). Filter relevant datasets by product_id, category_id, warehouse_id, supplier_id, customer_id, active, status, type, from and to. Dates are inclusive ISO dates. Exports fetch every matching page in the browser. Printing reports prints the current page.

Catalog entries require name and active. Category supports description. Warehouse requires code and accepts location, address, contact, phone. Customer and supplier codes are generated. Contacts accept email, phone, address and city. Suppliers also accept company, contact and country.

Example product with an existing category:

```json
{"name":"USB Hub","sku":"HUB-01","barcode":null,"description":"Four ports","category_id":1,"unit":"pc","purchase_price":800,"selling_price":950,"minimum":5,"active":true}
```

Example purchase draft with existing IDs:

```json
{"supplier_id":1,"warehouse_id":1,"date":"2026-12-30","expected":"2026-12-31","discount":0,"tax":0,"notes":"First receipt","items":[{"product_id":1,"quantity":100,"price":800}]}
```

For sales omit supplier_id and expected. Use customer_id or null for walk-in. Item prices are document-specific. The server calculates totals. Successful creation returns a record or ID, HTTP 201 for catalog and draft creation, 200 for other writes and 204 for catalog deletion. Expect 400 for invalid input, 401 for missing sessions, 403 for denied roles, 404 for missing objects and 409 for conflicts such as `{"message":"Insufficient stock"}`. Security rejections can have an empty body.
