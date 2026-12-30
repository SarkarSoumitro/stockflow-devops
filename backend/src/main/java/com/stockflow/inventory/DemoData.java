package com.stockflow.inventory;

import com.stockflow.Core;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.boot.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Order(2)
@Profile("dev")
@ConditionalOnProperty(name = "SEED_DEMO_DATA", havingValue = "true")
@lombok.RequiredArgsConstructor
public class DemoData implements ApplicationRunner {
  private final Core c;
  private final Orders orders;

  @Transactional
  public void run(ApplicationArguments args) {
    c.lock();
    if (c.exists(
        "select 1 from products union all select 1 from warehouses union all select 1 from"
            + " categories union all select 1 from suppliers union all select 1 from customers"))
      return;
    var user = c.id("select min(id) from users where role='ADMIN'");
    SecurityContextHolder.getContext()
        .setAuthentication(new UsernamePasswordAuthenticationToken("" + user, null, List.of()));
    try {
      var wh = new ArrayList<Long>();
      for (String city : List.of("Dhaka Central", "Chattogram", "Khulna"))
        wh.add(
            c.id(
                "insert into warehouses(name,code,location,active) values(?,?,?,true) returning id",
                city + " Warehouse",
                "WH-" + wh.size(),
                city));
      var suppliers = new ArrayList<Long>();
      var customers = new ArrayList<Long>();
      var products = new ArrayList<Long>();
      String[] types = {
        "Laptops",
        "Mice",
        "Keyboards",
        "Displays",
        "Cables",
        "Storage",
        "Memory",
        "Adapters",
        "Printers",
        "Networking"
      };
      String[] names = {
        "Dell Laptop",
        "Logitech Mouse",
        "Mechanical Keyboard",
        "Samsung Monitor",
        "Ethernet Cable",
        "SSD",
        "RAM",
        "USB Hub",
        "Laser Printer",
        "Wi-Fi Router"
      };
      int[] costs = {54000, 850, 2600, 14500, 150, 4500, 2800, 970, 16500, 3100};
      for (int i = 0; i < 10; i++) {
        long category =
            c.id("insert into categories(name,active) values(?,true) returning id", types[i]);
        suppliers.add(
            c.id(
                "insert into suppliers(name,code,active) values(?,?,true) returning id",
                types[i] + " Distribution",
                "DEMO-S" + i));
        for (int j = 1; j <= 5; j++)
          products.add(
              c.id(
                  "insert into"
                      + " products(name,category_id,sku,unit,purchase_price,selling_price,minimum,active)"
                      + " values(?,?,?,'pc',?,?,5,true) returning id",
                  names[i] + " " + j,
                  category,
                  "DEMO-" + i + j,
                  costs[i],
                  costs[i] * 1.2));
      }
      for (int i = 0; i < 20; i++) {
        customers.add(
            c.id(
                "insert into customers(name,code,active) values(?,?,true) returning id",
                "Retail partner " + (i + 1),
                "DEMO-C" + i));
        var lines = new ArrayList<Orders.Line>();
        for (int j = 0; j < 3; j++) {
          int p = (i * 3 + j) % 50;
          lines.add(
              new Orders.Line(products.get(p), j == 2 ? 4 : 50, BigDecimal.valueOf(costs[p / 5])));
        }
        post(
            "purchases",
            new Orders.Draft(
                wh.get(i % 3),
                suppliers.get(i % 10),
                null,
                c.today().minusDays(29 - i),
                null,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                "Demo",
                lines));
      }
      for (int i = 0; i < 30; i++) {
        int p = (i % 20 * 3) % 50;
        post(
            "sales",
            new Orders.Draft(
                wh.get(i % 20 % 3),
                null,
                customers.get(i % 20),
                c.today().minusDays(29 - i),
                null,
                BigDecimal.ZERO,
                BigDecimal.ZERO,
                "Demo",
                List.of(
                    new Orders.Line(
                        products.get(p), 1 + i % 5, BigDecimal.valueOf(costs[p / 5] * 12L / 10)))));
      }
    } finally {
      SecurityContextHolder.clearContext();
    }
  }

  void post(String k, Orders.Draft d) {
    long id = (Long) orders.create(k, d).get("id");
    orders.post(k, id, "confirm");
    orders.post(k, id, k.equals("sales") ? "complete" : "receive");
  }
}
