# Posting rules

| Document | Allowed lifecycle | Stock effect |
|---|---|---|
| Purchase | DRAFT → CONFIRMED → RECEIVED | Full receipt credits each product once |
| Sale | DRAFT → CONFIRMED → COMPLETED | Completion debits each product and creates one invoice |
| Either | DRAFT or CONFIRMED → CANCELLED | None |
| Transfer | Immediate COMPLETED | Source minus Q and destination plus Q |
| Adjustment | Immediate | OPENING_BALANCE or MANUAL_IN adds Q. MANUAL_OUT subtracts Q. |

Only drafts can be edited. Confirmation checks sale availability without reservation. Receipt and completion lock the document and recheck its state. A database transaction advisory lock serializes writes before balance row locks, including concurrent inserts for new pairs. Orders visit products by ID. This conservative strategy trades throughput for predictable ordering. Every movement, balance, document change, invoice and audit write commits or rolls back together. A retry after posting is a conflict. Supply the same transfer UUID when retrying.

All unit counts are positive whole numbers. Record opening stock only before any movement. Give a reason for manual corrections or damaged stock. Reference the original document in the reason when correcting an operational mistake. Corrections do not change financial history. Empty a warehouse and resolve all draft or confirmed orders before deactivating it.

Zero is OUT_OF_STOCK. Positive quantity at or below the warehouse override or product minimum is LOW_STOCK. Other balances are IN_STOCK. Alerts count product and warehouse pairs. The estimate uses current purchase price times quantity. It is not an accounting cost basis.

The backend multiplies BigDecimal price by units and sums the lines. Discounts and taxes are absolute BDT amounts. Total equals subtotal minus discount plus tax. A discount cannot exceed subtotal. A completed sale stores identity, products, prices, customer and location details in its invoice. Reports count received purchases and completed sales by document date. Product filters allocate order totals proportionally to line values or equally for a zero subtotal. Stock reports show current balances. The business calendar defaults to Asia/Dhaka.
