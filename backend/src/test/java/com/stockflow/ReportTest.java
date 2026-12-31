package com.stockflow;

import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;


class ReportTest extends WorkflowFixture {

  @Test
  void reportsCountOnlyPostedOrdersIncludingTaxAndDiscount() throws Exception {
    sell();
    draft("sales", 0, List.of(item(p, 2)));
    for (String report : List.of("daily", "monthly", "top", "sales", "customer", "supplier", "purchases")) {
      boolean purchase = report.equals("supplier") || report.equals("purchases");
      var rows = call("GET", "reports/" + report, null, 200).required("items");
      assertEquals(1, rows.size(), report);
      assertEquals(purchase ? 100 : 30, rows.get(0).required("units").asInt(), report);
      assertEquals(purchase ? 200100 : 60100,
          rows.get(0).required("total").decimalValue().movePointRight(2).intValueExact(), report);
    }
    assertEquals(70, call("GET", "dashboard", null, 200).required("units").asInt());
    for (String report : List.of("warehouse", "inventory")) {
      var rows = call("GET", "reports/" + report + "?product_id=" + p
          + "&warehouse_id=1", null, 200);
      assertEquals(70, rows.at("/items/0/quantity").asInt());
    }
    var value = call("GET", "reports/valuation?warehouse_id=1", null, 200);
    assertEquals(700, value.at("/items/0/estimated_value").decimalValue().intValueExact());
    assertEquals(3, call("GET", "reports/out", null, 200).required("total").asInt());
    var movements = call("GET", "reports/movements?product_id=" + p, null, 200);
    assertEquals(2, movements.required("total").asInt());
  }

  @Test
  void filtersUseInclusiveDatesAndDestinationWarehouse() throws Exception {
    transfer();
    for (String path : List.of("sales?product_id=" + p, "transfers?warehouse_id=2",
        "reports/daily?from=2026-01-01&to=2026-01-01", "products?q=lapTOP&active=true")) {
      assertEquals(1, call("GET", path, null, 200).required("total").asInt(), path);
    }
    for (String path : List.of("reports/daily?from=2026-01-02", "sales?product_id=" + second,
        "inventory?status=alerts&product_id=" + p)) {
      assertEquals(0, call("GET", path, null, 200).required("total").asInt(), path);
    }
    call("GET", "products?size=201", null, 400);
    call("GET", "products?page=-1", null, 400);
    call("GET", "reports/unknown", null, 404);
  }
}
