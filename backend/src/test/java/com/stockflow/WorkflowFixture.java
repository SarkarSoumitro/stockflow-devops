package com.stockflow;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import com.fasterxml.jackson.databind.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;

@SpringBootTest
@AutoConfigureMockMvc(print=org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint.NONE)
abstract class WorkflowFixture {
  @Autowired MockMvc mvc;
  @Autowired JdbcTemplate db;
  @Autowired ObjectMapper json;
  static String secret = UUID.randomUUID().toString(), mail = "owner@example.test";

  @DynamicPropertySource
  static void config(DynamicPropertyRegistry p) {
    if (!"jdbc:postgresql://test-db:5432/stock_test".equals(System.getenv("SPRING_DATASOURCE_URL")))
      throw new IllegalStateException("Use isolated Compose test-db");
    p.add("JWT_SECRET", () -> secret);
    p.add("ADMIN_PASSWORD", () -> secret);
    p.add("ADMIN_EMAIL", () -> mail);
    // Keep the same disposable database across runs, with an isolated schema per run.
    p.add("spring.flyway.default-schema", () -> schema);
    p.add(
        "spring.datasource.url",
        () -> System.getenv("SPRING_DATASOURCE_URL") + "?currentSchema=" + schema);
  }

  static String schema = "run" + UUID.randomUUID().toString().replace("-", "");
  String token;

  MockHttpServletResponse send(String method, String path, Object data) throws Exception {
    var req = request(HttpMethod.valueOf(method), "/api/v1/" + path).header("X-StockFlow", "1");
    if (token != null) req.header("Authorization", "Bearer " + token);
    if (data != null) req.contentType("application/json").content(json.writeValueAsBytes(data));
    return mvc.perform(req).andReturn().getResponse();
  }

  JsonNode call(String method, String path, Object data, int status) throws Exception {
    var r = send(method, path, data);
    assertEquals(
        status, r.getStatus(), path + " " + (r.getStatus() >= 400 ? r.getContentAsString() : ""));
    return json.readTree(r.getContentAsByteArray());
  }

  int add(String k, Object data) throws Exception {
    return call("POST", k, data, 201).path("id").asInt();
  }

  int product(String name, int cat) throws Exception {
    return add("products", productData(name, cat, 20));
  }

  Map<String, Object> productData(String name, int cat, int price) {
    return Map.of(
        "name",
        name,
        "sku",
        name,
        "active",
        true,
        "minimum",
        5,
        "category_id",
        cat,
        "unit",
        "pc",
        "purchase_price",
        10,
        "selling_price",
        price);
  }

  Map<?, ?> item(int p, int q) {
    return Map.of("product_id", p, "quantity", q, "price", 20);
  }

  String draft(String kind, int supplier, List<?> items) throws Exception {
    var d =
        new HashMap<String, Object>(
            Map.of(
                "warehouse_id", 1, "date", "2026-01-01", "discount", 1, "tax", 2, "items", items));
    if (supplier > 0) d.put("supplier_id", supplier);
    return kind + "/" + add(kind, d);
  }

  long stock(int w) {
    return db.queryForObject(
        "select coalesce(sum(quantity),0) from inventory where warehouse_id=?", Long.class, w);
  }

  void post(String path, int status) throws Exception {
    call("POST", path, null, status);
  }

  void login() throws Exception {
    token =
        call("POST", "auth/login", Map.of("email", mail, "password", secret), 200)
            .path("accessToken")
            .asText();
  }

  int p, second, supplier, cat;
  String po, sale;

  @org.junit.jupiter.api.BeforeEach
  void resetFixture() {
    assertEquals(schema, db.queryForObject("select current_schema()", String.class));
    db.execute("truncate categories, products, warehouses, suppliers, customers, orders,"
        + " inventory, transfers, stock_movements, refresh_tokens, activities restart identity cascade");
    db.update("delete from users where email <> ?", mail);
  }

  void catalog() throws Exception {
    login();
    cat = add("categories", Map.of("name", "Devices", "active", true));
    p = product("Laptop", cat);
    second = product("Mouse", cat);
    supplier = add("suppliers", Map.of("name", "Local", "active", true));
    add("customers", Map.of("name", "Guest", "active", true));
    for (String w : List.of("Dhaka", "Khulna"))
      add("warehouses", Map.of("name", w, "code", w, "active", true));
  }

  void receive() throws Exception {
    catalog();
    po = draft("purchases", supplier, List.of(item(p, 100)));
    post(po + "/confirm", 200);
    assertEquals(0, stock(1));
    post(po + "/receive", 200);
  }

  void sell() throws Exception {
    receive();
    sale = draft("sales", 0, List.of(item(p, 30)));
    post(sale + "/confirm", 200);
    post(sale + "/complete", 200);
  }

  void transfer() throws Exception {
    sell();
    var transfer =
        Map.of(
            "product_id",
            p,
            "warehouse_id",
            1,
            "destination_id",
            2,
            "quantity",
            20,
            "reason",
            "Restock",
            "request_id",
            UUID.randomUUID());
    call("POST", "transfers", transfer, 200);
    call("POST", "transfers", transfer, 409);
    assertEquals(50, stock(1));
    assertEquals(20, stock(2));
  }
}
