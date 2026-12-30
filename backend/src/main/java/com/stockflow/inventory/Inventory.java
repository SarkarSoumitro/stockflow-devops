package com.stockflow.inventory;

import static com.stockflow.Core.*;

import com.stockflow.Core;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@Transactional
@lombok.RequiredArgsConstructor
public class Inventory {
  private final Core c;

  public record Adjustment(
      @Positive long warehouse_id,
      @Positive long product_id,
      @Positive int quantity,
      @NotBlank @Size(max = 500) String reason,
      @NotNull @Pattern(regexp = "MANUAL_IN|MANUAL_OUT|OPENING_BALANCE") String type) {}

  public record Transfer(
      @Positive long warehouse_id,
      @Positive long destination_id,
      @Positive long product_id,
      @Positive int quantity,
      @NotBlank @Size(max = 500) String reason,
      @NotNull UUID request_id) {}

  record Limit(
      @Positive long warehouse_id,
      @Positive long product_id,
      @PositiveOrZero Integer minimum_override) {}

  void active(long w, long p) {
    check(
        c.exists("select 1 from warehouses where id=? and active", w)
            && c.exists("select 1 from products where id=? and active", p),
        "Inactive warehouse or product");
  }

  long available(long w, long p) {
    return c.id(
        "select coalesce((select quantity from inventory where warehouse_id=? and product_id=?),0)",
        w,
        p);
  }

  void move(long w, long p, int qty, String type, String ref, long id, String reason) {
    active(w, p);
    check(qty > 0, "Positive quantity required");
    c.db.update(
        "insert into inventory(warehouse_id,product_id) values(?,?) on conflict do nothing", w, p);
    long before =
        c.id(
            "select quantity from inventory where warehouse_id=? and product_id=? for update",
            w,
            p);
    long after = before + (type.endsWith("OUT") ? -qty : qty);
    conflict(after >= 0, "Insufficient stock");
    c.db.update(
        "update inventory set quantity=? where warehouse_id=? and product_id=?", after, w, p);
    c.db.update(
        "insert into"
            + " stock_movements(warehouse_id,product_id,type,quantity,previous,updated,reference_type,reference_id,reason,performed_by)"
            + " values(?,?,?,?,?,?,?,?,?,?)",
        w,
        p,
        type,
        qty,
        before,
        after,
        ref,
        id,
        reason,
        c.actor());
  }

  @PutMapping("/inventory/minimum")
  public void limit(@RequestBody @Valid Limit l) {
    c.lock();
    active(l.warehouse_id, l.product_id);
    c.db.update(
        "insert into inventory(warehouse_id,product_id,minimum_override) values(?,?,?) on"
            + " conflict(warehouse_id,product_id) do update set"
            + " minimum_override=excluded.minimum_override",
        l.warehouse_id,
        l.product_id,
        l.minimum_override);
    c.audit("Threshold", "products", l.product_id);
  }

  @PostMapping("/adjustments")
  public Map<?, ?> adjust(@RequestBody @Valid Adjustment a) {
    c.lock();
    if (a.type.equals("OPENING_BALANCE"))
      conflict(
          !c.exists(
              "select 1 from stock_movements where warehouse_id=? and product_id=?",
              a.warehouse_id,
              a.product_id),
          "Opening already recorded");
    long id = c.id("select nextval('document_no')");
    move(a.warehouse_id, a.product_id, a.quantity, a.type, "adjustment", id, a.reason);
    c.audit(a.type, "adjustment", id);
    return Map.of("id", id);
  }

  @PostMapping("/transfers")
  public Map<?, ?> transfer(@RequestBody @Valid Transfer t) {
    c.lock();
    check(t.warehouse_id != t.destination_id, "Choose two different warehouses");
    long id =
        c.id(
            "insert into"
                + " transfers(number,request_id,warehouse_id,destination_id,product_id,quantity,reason,created_by)"
                + " values('TR-'||nextval('document_no'),?,?,?,?,?,?,?) returning id",
            t.request_id,
            t.warehouse_id,
            t.destination_id,
            t.product_id,
            t.quantity,
            t.reason,
            c.actor());
    move(t.warehouse_id, t.product_id, t.quantity, "TRANSFER_OUT", "transfer", id, t.reason);
    move(t.destination_id, t.product_id, t.quantity, "TRANSFER_IN", "transfer", id, t.reason);
    c.audit("Transferred", "transfers", id);
    return Map.of("id", id);
  }
}
