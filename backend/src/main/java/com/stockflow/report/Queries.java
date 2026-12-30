package com.stockflow.report;

import static com.stockflow.Core.*;

import com.stockflow.Core;
import java.time.*;
import java.util.*;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
@lombok.RequiredArgsConstructor
@Transactional(readOnly = true)
public class Queries {
  private final Core c;
  static final String KINDS =
      "products|suppliers|customers|categories|warehouses|sales|purchases|inventory|stock-movements|transfers|activities|invoices|users";
  static final String LINES =
      """
select o.id,o.number,o.kind,o.date,o.warehouse_id,w.name warehouse,i.product_id,p.name product,p.category_id,i.quantity,i.price,i.line_total,
case when o.subtotal=0 then o.total/count(*) over(partition by o.id)
else i.line_total*o.total/o.subtotal end amount,coalesce(b.name,s.name,'Walk-in') party,o.customer_id,o.supplier_id
from orders o join order_items i on i.order_id=o.id join products p on p.id=i.product_id
join warehouses w on w.id=o.warehouse_id left join customers b on b.id=o.customer_id left join suppliers s on s.id=o.supplier_id
where o.status in ('COMPLETED','RECEIVED')
""";

  String source(String k) {
    return switch (k) {
      case "products" ->
          "select p.*,c.name category from products p join categories c on p.category_id=c.id";
      case "suppliers", "customers", "warehouses", "categories" -> "select * from " + k;
      case "users" -> "select id,name,email,role,active,created_at from users";
      case "inventory" -> "select * from balances";
      case "sales", "purchases" ->
          "select o.*,w.name warehouse,coalesce(b.name,s.name,'Walk-in') party from orders o join"
              + " warehouses w on w.id=o.warehouse_id left join customers b on b.id=o.customer_id"
              + " left join suppliers s on s.id=o.supplier_id where kind='"
              + k
              + "'";
      case "activities" ->
          "select a.*,u.name actor from activities a join users u on u.id=a.user_id";
      case "stock-movements", "transfers" -> {
        boolean transfer = k.equals("transfers");
        yield "select m.*,w.name warehouse,p.name product,p.category_id,u.name actor"
            + (transfer
                ? ",d.name destination from transfers m join warehouses d on d.id=m.destination_id"
                : " from stock_movements m")
            + " join warehouses w on w.id=m.warehouse_id join products p on p.id=m.product_id join"
            + " users u on u.id=m."
            + (transfer ? "created_by" : "performed_by");
      }
      case "invoices" ->
          "select id,number,order_id,snapshot->>'party' party,(snapshot->>'total')::numeric"
              + " total,created_at from invoices";
      default -> throw new IllegalArgumentException();
    };
  }

  @GetMapping("/{kind:" + KINDS + "}")
  public Map<?, ?> list(@PathVariable String kind, @RequestParam Map<String, String> params) {
    return page(kind, source(kind), params, "");
  }

  @GetMapping(
      "/{kind:products|categories|warehouses|customers|suppliers|transfers|stock-movements|activities|invoices|users}/{id}")
  public Map<?, ?> detail(@PathVariable String kind, @PathVariable long id) throws Exception {
    if (kind.equals("invoices")) {
      var row = c.one("select number,snapshot::text data from invoices where id=?", id);
      return Map.of(
          "number", row.get("number"), "data", mapper.readTree(row.get("data").toString()));
    }
    var row = c.one("select * from (" + source(kind) + ") v where id=?", id);
    if (kind.equals("suppliers") || kind.equals("customers"))
      row.put(
          "posted_total",
          c.one(
                  "select coalesce(sum(total),0) amount from orders where status in"
                      + " ('RECEIVED','COMPLETED') and "
                      + (kind.equals("suppliers") ? "supplier_id" : "customer_id")
                      + "=?",
                  id)
              .get("amount"));
    if (kind.equals("warehouses"))
      row.put(
          "estimated_value",
          c.one("select coalesce(sum(valuation),0) amount from balances where warehouse_id=?", id)
              .get("amount"));
    return row;
  }

  private final com.fasterxml.jackson.databind.ObjectMapper mapper;

  @GetMapping("/reports/{kind}")
  public Map<?, ?> report(@PathVariable String kind, @RequestParam Map<String, String> params) {
    return switch (kind) {
      case "inventory", "warehouse" -> page("inventory", source("inventory"), params, "");
      case "low", "out" ->
          page(
              "inventory",
              source("inventory")
                  + " where status='"
                  + (kind.equals("low") ? "LOW_STOCK" : "OUT_OF_STOCK")
                  + "'",
              params,
              "");
      case "valuation" ->
          page(
              "inventory",
              source("inventory"),
              params,
              "select warehouse_id,warehouse,sum(valuation) estimated_value,sum(quantity) units"
                  + " from filtered group by warehouse_id,warehouse");
      case "movements" -> page("stock-movements", source("stock-movements"), params, "");
      case "sales", "purchases", "daily", "monthly", "top", "supplier", "customer" -> {
        String group =
            switch (kind) {
              case "daily" -> "date";
              case "monthly" -> "to_char(date,'YYYY-MM')";
              case "top" -> "product_id,product";
              case "supplier" -> "supplier_id,party";
              case "customer" -> "customer_id,party";
              default -> "id,number,date,warehouse,party";
            };
        String select = group + (kind.equals("monthly") ? " as month" : "");
        yield page(
            "lines",
            "select * from ("
                + LINES
                + ") lines where kind='"
                + (kind.equals("supplier") || kind.equals("purchases") ? "purchases" : "sales")
                + "'",
            params,
            "select "
                + select
                + ",sum(quantity) units,round(sum(amount),2) total from filtered group by "
                + group);
      }
      default -> throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown report");
    };
  }

  Map<?, ?> page(String k, String sql, Map<String, String> p, String aggregate) {
    int page = Integer.parseInt(p.getOrDefault("page", "0")),
        size = Integer.parseInt(p.getOrDefault("size", "20"));
    check(page >= 0 && size > 0 && size <= 200, "Invalid page");
    var args = new ArrayList<Object>();
    String where = " where true";
    for (String field :
        List.of(
            "product_id",
            "category_id",
            "warehouse_id",
            "customer_id",
            "supplier_id",
            "status",
            "type",
            "active",
            "id")) {
      String value = p.get(field);
      if (value == null || value.isBlank()) continue;
      if (field.equals("warehouse_id") && k.equals("transfers")) {
        where += " and (v.warehouse_id=? or v.destination_id=?)";
        args.add(Long.valueOf(value));
        args.add(Long.valueOf(value));
      } else if (field.equals("product_id") && Set.of("sales", "purchases").contains(k)) {
        where += " and exists(select from order_items where order_id=v.id and product_id=?)";
        args.add(Long.valueOf(value));
      } else if (field.equals("status") && value.equals("alerts") && k.equals("inventory"))
        where += " and v.status<>'IN_STOCK'";
      else {
        where += " and to_jsonb(v)->>'" + field + "'=?";
        args.add(value);
      }
    }
    if (!p.getOrDefault("q", "").isBlank()) {
      where += " and strpos(lower(to_jsonb(v)::text),lower(?))>0";
      args.add(p.get("q").strip());
    }
    for (String f : List.of("from", "to"))
      if (!p.getOrDefault(f, "").isBlank() && !k.equals("inventory")) {
        String date =
            Set.of("lines", "sales", "purchases").contains(k)
                ? "v.date"
                : "(v.created_at at time zone ?)::date";
        if (date.contains("?")) args.add(c.zone);
        where += " and " + date + (f.equals("from") ? ">=" : "<=") + "?";
        args.add(LocalDate.parse(p.get(f)));
      }
    String base =
        "with filtered as (select * from ("
            + sql
            + ") v"
            + where
            + "), result as ("
            + (aggregate.isBlank() ? "select * from filtered" : aggregate)
            + ") ";
    long total = c.id(base + "select count(*) from result", args.toArray());
    String sort =
        p.getOrDefault(
            "sort",
            k.equals("inventory")
                ? "product"
                : aggregate.isBlank() ? "id" : aggregate.contains("units") ? "units" : "warehouse");
    check(sort.matches("[a-z_]{1,40}"), "Invalid sort");
    args.add(sort);
    args.add(size);
    args.add((long) page * size);
    return Map.of(
        "total",
        total,
        "items",
        c.db.queryForList(
            base
                + "select * from result r order by to_jsonb(r)->? "
                + ("asc".equals(p.get("direction")) ? "asc" : "desc")
                + ",to_jsonb(r) limit ? offset ?",
            args.toArray()));
  }

  @GetMapping("/dashboard")
  public Map<String, Object> dashboard() {
    Map<String, Object> result = new LinkedHashMap<>();
    for (String k : List.of("products", "categories", "suppliers", "customers", "warehouses"))
      result.put(k, c.id("select count(*) from " + k));
    result.putAll(
        c.one(
            "select coalesce(sum(quantity),0) units,coalesce(sum(valuation),0)"
                + " estimated_value,count(*) filter(where status='LOW_STOCK') low_stock,count(*)"
                + " filter(where quantity=0) out_of_stock from balances"));
    var now = c.today();
    result.putAll(
        c.one(
            "select coalesce(sum(total) filter(where status='COMPLETED' and date=?),0)"
                + " today_sales,coalesce(sum(total) filter(where status='COMPLETED'),0)"
                + " monthly_sales,coalesce(sum(total) filter(where status='RECEIVED'),0)"
                + " monthly_purchases from orders where date between ? and ?",
            now,
            now.withDayOfMonth(1),
            now));
    result.put(
        "trend",
        c.db.queryForList(
            "select date,coalesce(sum(total) filter(where status='COMPLETED'),0)"
                + " sales,coalesce(sum(total) filter(where status='RECEIVED'),0) purchases from"
                + " orders where date between ? and ? and status in ('COMPLETED','RECEIVED') group"
                + " by date order by date",
            now.minusDays(29),
            now));
    result.put("top", report("top", Map.of("size", "5")).get("items"));
    result.put(
        "locations",
        c.db.queryForList("select warehouse,sum(quantity) units from balances group by warehouse"));
    result.put(
        "mix",
        c.db.queryForList(
            "select c.name,count(p.id) products from categories c left join products p on"
                + " p.category_id=c.id group by c.id"));
    result.put(
        "movement",
        c.db.queryForList(
            "select (created_at at time zone ?)::date date,sum(quantity) units from stock_movements"
                + " group by 1 order by 1 desc limit 30",
            c.zone));
    for (String k : List.of("sales", "purchases", "stock-movements"))
      result.put(k, list(k, Map.of("size", "5")).get("items"));
    if (org.springframework.security.core.context.SecurityContextHolder.getContext()
        .getAuthentication()
        .getAuthorities()
        .stream()
        .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN")))
      result.put("activities", list("activities", Map.of("size", "5")).get("items"));
    result.put("warnings", list("inventory", Map.of("size", "5", "status", "alerts")).get("items"));
    return result;
  }
}
