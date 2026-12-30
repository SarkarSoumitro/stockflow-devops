package com.stockflow;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

import com.fasterxml.jackson.databind.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpMethod;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.*;

@SpringBootTest
@AutoConfigureMockMvc(print=org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint.NONE)
class WorkflowTest {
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

  @Test
  void refreshRotationAndLogout() throws Exception {
    var first=send("POST","auth/login",Map.of("email",mail,"password",secret));
    var original=first.getCookie("sf");
    assertNotNull(original);
    assertTrue(original.isHttpOnly());
    var renewed=mvc.perform(request(HttpMethod.POST,"/api/v1/auth/refresh").header("X-StockFlow","1").cookie(original)).andReturn().getResponse();
    assertEquals(200,renewed.getStatus());
    var replacement=renewed.getCookie("sf");
    assertNotEquals(original.getValue(),replacement.getValue());
    assertEquals(401,mvc.perform(request(HttpMethod.POST,"/api/v1/auth/refresh").header("X-StockFlow","1").cookie(original)).andReturn().getResponse().getStatus());
    token=json.readTree(renewed.getContentAsByteArray()).path("accessToken").asText();
    call("GET","auth/me",null,200);
    mvc.perform(request(HttpMethod.POST,"/api/v1/auth/logout").header("X-StockFlow","1").cookie(replacement));
    call("GET","auth/me",null,401);
  }

  @Test
  void workflows() throws Exception {
    call("GET", "products", null, 401);
    token =
        call("POST", "auth/login", Map.of("email", mail, "password", secret), 200)
            .path("accessToken")
            .asText();
    assertTrue(
        new BCryptPasswordEncoder()
            .matches(secret, db.queryForObject("select password_hash from users", String.class)));
    int cat = add("categories", Map.of("name", "Devices", "active", true));
    int p = product("Laptop", cat), second = product("Mouse", cat);
    call("POST", "products", productData("Laptop", cat, 5), 409);
    call("POST", "products", Map.of("name", ""), 400);
    call("DELETE", "categories/" + cat, null, 409);
    call("DELETE", "products/" + product("Unused", cat), null, 204);
    int supplier = add("suppliers", Map.of("name", "Local", "active", true));
    add("customers", Map.of("name", "Guest", "active", true));
    for (String w : List.of("Dhaka", "Khulna"))
      add("warehouses", Map.of("name", w, "code", w, "active", true));
    String po = draft("purchases", supplier, List.of(item(p, 100)));
    post(po + "/confirm", 200);
    assertEquals(0, stock(1));
    post(po + "/receive", 200);
    post(po + "/receive", 409);
    assertEquals(100, stock(1));
    String sale = draft("sales", 0, List.of(item(p, 30)));
    post(sale + "/confirm", 200);
    post(sale + "/complete", 200);
    post(sale + "/complete", 409);
    assertEquals(70, stock(1));
    post(draft("sales", 0, List.of(item(p, 100))) + "/confirm", 409);
    call("PUT", "products/" + p, productData("Laptop", cat, 700), 200);
    assertEquals(601, call("GET", "invoices/1", null, 200).at("/data/total").asInt());
    assertEquals(20, call("GET", "invoices/1", null, 200).at("/data/items/0/price").asInt());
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
    post(multi + "/complete", 409);
    assertEquals(50, stock(1));
    String a = draft("sales", 0, List.of(item(p, 40))), b = draft("sales", 0, List.of(item(p, 40)));
    post(a + "/confirm", 200);
    post(b + "/confirm", 200);
    try (var pool = Executors.newFixedThreadPool(2)) {
      var x = pool.submit(() -> send("POST", a + "/complete", null).getStatus());
      var y = pool.submit(() -> send("POST", b + "/complete", null).getStatus());
      assertEquals(Set.of(200, 409), Set.of(x.get(), y.get()));
    }
    assertEquals(10, stock(1));
    assertThrows(
        org.springframework.dao.DataIntegrityViolationException.class,
        () -> db.update("update inventory set quantity=-1"));
    call("GET", "dashboard", null, 200);
    for (String r :
        List.of(
            "sales",
            "daily",
            "monthly",
            "purchases",
            "top",
            "customer",
            "supplier",
            "movements",
            "inventory",
            "valuation",
            "warehouse",
            "out")) call("GET", "reports/" + r, null, 200);
    call(
        "POST",
        "users",
        Map.of(
            "name",
            "Clerk",
            "role",
            "STAFF",
            "email",
            "staff@example.test",
            "active",
            true,
            "password",
            secret),
        200);
    token =
        call("POST", "auth/login", Map.of("email", "staff@example.test", "password", secret), 200)
            .path("accessToken")
            .asText();
    call("POST", "adjustments", adjustment, 403);
    call("GET", "users", null, 403);
    call("GET", "inventory", null, 200);
  }
}
