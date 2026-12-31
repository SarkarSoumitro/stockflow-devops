package com.stockflow;

import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import java.util.concurrent.*;

class StockPostingTest extends WorkflowFixture {

  @Test
  void failedMultiItemSaleLeavesBalancesAndLedgerIntact() throws Exception {
    transfer();
    var adjustment =
        Map.of(
            "warehouse_id",
            1,
            "product_id",
            second,
            "quantity",
            2,
            "reason",
            "Count",
            "type",
            "MANUAL_IN");
    call("POST", "adjustments", adjustment, 200);
    assertEquals(1, call("GET", "reports/low", null, 200).path("total").asInt());
    var multi = draft("sales", 0, List.of(item(p, 5), item(second, 2)));
    post(multi + "/confirm", 200);
    call(
        "POST",
        "adjustments",
        Map.of(
            "warehouse_id",
            1,
            "product_id",
            second,
            "quantity",
            2,
            "reason",
            "Damage",
            "type",
            "MANUAL_OUT"),
        200);
    var before = db.queryForList("select * from stock_movements order by id");
    post(multi + "/complete", 409);
    assertEquals(50, stock(1));
    assertEquals(before, db.queryForList("select * from stock_movements order by id"));
    assertEquals(1, db.queryForObject("select count(*) from invoices", Integer.class));
  }

  @Test
  void competingSalesCannotOversell() throws Exception {
    transfer();
    String a = draft("sales", 0, List.of(item(p, 40))), b = draft("sales", 0, List.of(item(p, 40)));
    post(a + "/confirm", 200);
    post(b + "/confirm", 200);
    try (var pool = Executors.newFixedThreadPool(2)) {
      var start = new CyclicBarrier(2);
      var x = pool.submit(() -> {
        start.await(5, TimeUnit.SECONDS);
        return send("POST", a + "/complete", null).getStatus();
      });
      var y = pool.submit(() -> {
        start.await(5, TimeUnit.SECONDS);
        return send("POST", b + "/complete", null).getStatus();
      });
      assertEquals(Set.of(200, 409), Set.of(x.get(), y.get()));
    }
    assertEquals(10, stock(1));
    assertThrows(
        org.springframework.dao.DataIntegrityViolationException.class,
        () -> db.update("update inventory set quantity=-1"));
  }

  @Test
  void thresholdChangesAlertsWithoutChangingStock() throws Exception {
    receive();
    call("PUT", "inventory/minimum",
        Map.of("warehouse_id", 1, "product_id", p, "minimum_override", 101), 200);
    var alerts = call("GET", "inventory?status=alerts&product_id=" + p, null, 200);
    assertEquals("LOW_STOCK", alerts.at("/items/0/status").asText());
    assertEquals(100, stock(1));
  }

  @Test
  void openingBalanceIsRecordedOnceAndRejectsFractionalUnits() throws Exception {
    catalog();
    var data = new HashMap<String, Object>();
    data.put("warehouse_id", 1);
    data.put("product_id", p);
    data.put("type", "OPENING_BALANCE");
    data.put("reason", "Initial count");
    for (Number invalid : List.of(0, -1, 1.5)) {
      data.put("quantity", invalid);
      call("POST", "adjustments", data, 400);
    }
    data.put("quantity", 15);
    call("POST", "adjustments", data, 200);
    call("POST", "adjustments", data, 409);
    assertEquals(15, stock(1));
    assertEquals(1, db.queryForObject("select count(*) from stock_movements", Integer.class));
  }
}
