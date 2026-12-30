package com.stockflow.inventory;

import static com.stockflow.Core.*;

import com.stockflow.Core;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/{kind:sales|purchases}")
@Transactional
@lombok.RequiredArgsConstructor
public class Orders {
  private final Core c;
  private final Inventory stock;

  public record Line(
      @Positive long product_id,
      @Positive int quantity,
      @NotNull @PositiveOrZero @Digits(integer = 14, fraction = 2) BigDecimal price) {}

  public record Draft(
      @Positive long warehouse_id,
      Long supplier_id,
      Long customer_id,
      @NotNull LocalDate date,
      LocalDate expected,
      @NotNull @PositiveOrZero @Digits(integer = 14, fraction = 2) BigDecimal discount,
      @NotNull @PositiveOrZero @Digits(integer = 14, fraction = 2) BigDecimal tax,
      @Size(max = 2000) String notes,
      @NotEmpty @Size(max = 200) List<@NotNull @Valid Line> items) {}

  public static BigDecimal subtotal(List<Line> items) {
    return items.stream()
        .map(l -> l.price.multiply(BigDecimal.valueOf(l.quantity)))
        .reduce(BigDecimal.ZERO, BigDecimal::add);
  }

  @PostMapping
  @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
  public Map<String, Object> create(@PathVariable String kind, @Valid @RequestBody Draft d) {
    return save(kind, null, d);
  }

  @PutMapping("/{id}")
  public Map<String, Object> edit(
      @PathVariable String kind, @PathVariable Long id, @Valid @RequestBody Draft d) {
    return save(kind, id, d);
  }

  Map<String, Object> save(String kind, Long id, Draft d) {
    c.lock();
    boolean sale = kind.equals("sales");
    if (sale)
      check(
          d.supplier_id == null
              && (d.customer_id == null
                  || c.exists("select 1 from customers where active and id=?", d.customer_id)),
          "Invalid customer");
    else
      check(
          d.customer_id == null
              && c.exists("select 1 from suppliers where active and id=?", d.supplier_id),
          "Choose supplier");
    check(
        d.expected == null || !d.expected.isBefore(d.date), "Expected delivery precedes purchase");
    var subtotal = subtotal(d.items);
    check(d.discount.compareTo(subtotal) <= 0, "Discount exceeds subtotal");
    var total = subtotal.subtract(d.discount).add(d.tax);
    if (id == null)
      id =
          c.id(
              "insert into"
                  + " orders(number,kind,supplier_id,customer_id,warehouse_id,date,expected,status,subtotal,discount,tax,total,notes,created_by)"
                  + " values(?||nextval('document_no'),?,?,?,?,?,?,'DRAFT',?,?,?,?,?,?) returning"
                  + " id",
              sale ? "SO-" : "PO-",
              kind,
              d.supplier_id,
              d.customer_id,
              d.warehouse_id,
              d.date,
              d.expected,
              subtotal,
              d.discount,
              d.tax,
              total,
              d.notes,
              c.actor());
    else {
      conflict(
          c.db.update(
                  "update orders set"
                      + " supplier_id=?,customer_id=?,warehouse_id=?,date=?,expected=?,subtotal=?,discount=?,tax=?,total=?,notes=?"
                      + " where id=? and kind=? and status='DRAFT'",
                  d.supplier_id,
                  d.customer_id,
                  d.warehouse_id,
                  d.date,
                  d.expected,
                  subtotal,
                  d.discount,
                  d.tax,
                  total,
                  d.notes,
                  id,
                  kind)
              == 1,
          "Only drafts can be edited");
      c.db.update("delete from order_items where order_id=?", id);
    }
    for (var l : d.items) {
      stock.active(d.warehouse_id, l.product_id);
      c.db.update(
          "insert into order_items(order_id,product_id,quantity,price) values(?,?,?,?)",
          id,
          l.product_id,
          l.quantity,
          l.price);
    }
    c.audit("Drafted", kind, id);
    return detail(kind, id);
  }

  @GetMapping("/{id}")
  public Map<String, Object> detail(@PathVariable String kind, @PathVariable long id) {
    var row =
        c.one(
            """
select o.*,w.name warehouse,w.address warehouse_address,coalesce(s.name,b.name,'Walk-in') party,
b.address customer_address,b.phone customer_phone,b.email customer_email,u.name author
from orders o join warehouses w on w.id=o.warehouse_id join users u on u.id=o.created_by
left join suppliers s on s.id=o.supplier_id left join customers b on b.id=o.customer_id where o.kind=? and o.id=?
""",
            kind,
            id);
    row.put(
        "items",
        c.db.queryForList(
            "select i.*,p.name,p.sku from order_items i join products p on p.id=i.product_id where"
                + " order_id=? order by product_id",
            id));
    return row;
  }

  @PostMapping("/{id}/{action:confirm|cancel|complete|receive}")
  public Map<String, Object> post(
      @PathVariable String kind, @PathVariable long id, @PathVariable String action)
      throws RuntimeException {
    c.lock();
    var o = c.one("select * from orders where kind=? and id=? for update", kind, id);
    String status = o.get("status").toString();
    boolean sale = kind.equals("sales");
    long w = (Long) o.get("warehouse_id");
    String next;
    if (action.equals("cancel")) {
      conflict(Set.of("DRAFT", "CONFIRMED").contains(status), "Already posted or cancelled");
      next = "CANCELLED";
    } else {
      boolean confirm = action.equals("confirm");
      conflict(
          confirm
              ? status.equals("DRAFT")
              : status.equals("CONFIRMED") && action.equals(sale ? "complete" : "receive"),
          "Invalid transition");
      next = confirm ? "CONFIRMED" : sale ? "COMPLETED" : "RECEIVED";
      for (var item :
          c.db.queryForList(
              "select product_id,quantity from order_items where order_id=? order by product_id",
              id)) {
        long p = (Long) item.get("product_id");
        int qty = (Integer) item.get("quantity");
        if (confirm) {
          stock.active(w, p);
          if (sale) conflict(stock.available(w, p) >= qty, "Insufficient stock");
        } else stock.move(w, p, qty, sale ? "SALE_OUT" : "PURCHASE_IN", kind, id, null);
      }
    }
    c.db.update("update orders set status=? where id=?", next, id);
    var result = detail(kind, id);
    if (next.equals("COMPLETED")) {
      result.put("authorized", c.one("select name from users where id=?", c.actor()).get("name"));
      result.put("invoice_date", c.today());
      result.put("currency", c.currency);
      c.db.update(
          "insert into invoices(number,order_id,snapshot) values(?,?,?::jsonb)",
          "INV-" + id,
          id,
          json(result));
    }
    c.audit(next, kind, id);
    return result;
  }

  private final com.fasterxml.jackson.databind.ObjectMapper mapper;

  String json(Object o) {
    try {
      return mapper.writeValueAsString(o);
    } catch (java.io.IOException e) {
      throw new IllegalStateException(e);
    }
  }
}
