package com.stockflow;

import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

class OrderTest extends WorkflowFixture {

  @Test
  void catalogConstraintsAndPasswordHash() throws Exception {
    catalog();
    assertTrue(
        new BCryptPasswordEncoder()
            .matches(secret, db.queryForObject("select password_hash from users", String.class)));
    call("POST", "products", productData("Laptop", cat, 5), 409);
    call("POST", "products", Map.of("name", ""), 400);
    call("DELETE", "categories/" + cat, null, 409);
    call("DELETE", "products/" + product("Unused", cat), null, 204);
  }

  @Test
  void duplicateReceiptCannotAddStockTwice() throws Exception {
    receive();
    post(po + "/receive", 409);
    assertEquals(100, stock(1));
  }

  @Test
  void completedSalePreservesInvoiceAndRejectsReplay() throws Exception {
    sell();
    post(sale + "/complete", 409);
    assertEquals(70, stock(1));
    post(draft("sales", 0, List.of(item(p, 100))) + "/confirm", 409);
    call("PUT", "products/" + p, productData("Laptop", cat, 700), 200);
    assertEquals(601, call("GET", "invoices/1", null, 200).at("/data/total").asInt());
    assertEquals(20, call("GET", "invoices/1", null, 200).at("/data/items/0/price").asInt());
  }

  @Test
  void cancelledDraftNeverPostsOrCreatesAnInvoice() throws Exception {
    receive();
    String path = draft("sales", 0, List.of(item(p, 3)));
    var revised = Map.of("warehouse_id", 1, "date", "2026-01-01",
        "discount", 1, "tax", 2, "items", List.of(item(p, 5)));
    call("PUT", path, revised, 200);
    var detail = call("GET", path, null, 200);
    assertEquals(101, detail.required("total").asInt());
    assertEquals(5, detail.at("/items/0/quantity").asInt());
    post(path + "/confirm", 200);
    post(path + "/cancel", 200);
    post(path + "/complete", 409);
    assertEquals(100, stock(1));
    assertEquals(0, call("GET", "invoices", null, 200).required("total").asInt());
  }
}
