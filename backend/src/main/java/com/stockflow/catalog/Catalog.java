package com.stockflow.catalog;

import static com.stockflow.Core.*;

import com.stockflow.Core;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.math.BigDecimal;
import java.util.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1")
@Transactional
@lombok.RequiredArgsConstructor
public class Catalog {
  private final Core c;
  static final String PATH = "/{kind:categories|products|customers|suppliers|warehouses}";

  record Entry(
      @NotBlank @Size(max = 150) String name,
      @NotNull Boolean active,
      String description,
      String sku,
      String barcode,
      Long category_id,
      String unit,
      @PositiveOrZero @Digits(integer = 14, fraction = 2) BigDecimal purchase_price,
      @PositiveOrZero @Digits(integer = 14, fraction = 2) BigDecimal selling_price,
      @PositiveOrZero Integer minimum,
      String company,
      String contact,
      @Email String email,
      String phone,
      String address,
      String city,
      String country,
      String location,
      String code) {}

  @PostMapping(PATH)
  @ResponseStatus(org.springframework.http.HttpStatus.CREATED)
  public Map<?, ?> add(@PathVariable String kind, @Valid @RequestBody Entry e) {
    return save(kind, null, e);
  }

  @PutMapping(PATH + "/{id}")
  public Map<?, ?> edit(
      @PathVariable String kind, @PathVariable Long id, @Valid @RequestBody Entry e) {
    return save(kind, id, e);
  }

  String required(String v) {
    check(v != null && !v.isBlank() && v.length() <= 100, "Code, SKU or unit missing or too long");
    return v.strip();
  }

  Map<?, ?> save(String kind, Long id, Entry e) {
    c.lock();
    var m = new LinkedHashMap<String, Object>();
    m.put("name", e.name.strip());
    m.put("active", e.active);
    switch (kind) {
      case "products" -> {
        check(
            e.minimum != null
                && e.purchase_price != null
                && e.selling_price != null
                && e.category_id != null,
            "Select category, prices and minimum");
        if (e.active)
          check(
              c.exists("select 1 from categories where id=? and active", e.category_id),
              "Select an active category");
        m.put("description", e.description);
        m.put("sku", required(e.sku).toUpperCase(Locale.ROOT));
        m.put("barcode", e.barcode == null || e.barcode.isBlank() ? null : e.barcode.strip());
        m.put("category_id", e.category_id);
        m.put("unit", required(e.unit));
        m.put("purchase_price", e.purchase_price);
        m.put("selling_price", e.selling_price);
        m.put("minimum", e.minimum);
      }
      case "categories" -> m.put("description", e.description);
      case "customers", "suppliers" -> {
        if (id == null)
          m.put(
              "code",
              (kind.equals("customers") ? "CUS-" : "SUP-")
                  + "%04d".formatted(c.id("select nextval('contact_code')")));
        m.put("email", e.email);
        m.put("phone", e.phone);
        m.put("address", e.address);
        m.put("city", e.city);
        if (kind.equals("suppliers")) {
          m.put("company", e.company);
          m.put("country", e.country);
          m.put("contact", e.contact);
        }
      }
      case "warehouses" -> {
        if (!e.active && id != null)
          conflict(
              !c.exists(
                  "select 1 from inventory where warehouse_id=? and quantity>0 union all select 1"
                      + " from orders where warehouse_id=? and status in ('DRAFT','CONFIRMED')",
                  id,
                  id),
              "Resolve orders and empty warehouse first");
        m.put("code", required(e.code));
        m.put("location", e.location);
        m.put("address", e.address);
        m.put("contact", e.contact);
        m.put("phone", e.phone);
      }
      default -> throw new IllegalArgumentException();
    }
    var fields = String.join(",", m.keySet());
    var slots = String.join(",", Collections.nCopies(m.size(), "?"));
    long key;
    if (id == null)
      key =
          c.id(
              "insert into " + kind + "(" + fields + ") values(" + slots + ") returning id",
              m.values().toArray());
    else {
      var values = new ArrayList<>(m.values());
      values.add(id);
      key =
          ((Number)
                  c.one(
                          "update "
                              + kind
                              + " set ("
                              + fields
                              + ")=("
                              + slots
                              + ") where id=? returning id",
                          values.toArray())
                      .get("id"))
              .longValue();
    }
    c.audit(id == null ? "Created" : "Updated", kind, key);
    return Map.of("id", key);
  }

  @DeleteMapping("/{kind:categories|products}/{id}")
  @ResponseStatus(org.springframework.http.HttpStatus.NO_CONTENT)
  public void delete(@PathVariable String kind, @PathVariable long id) {
    c.lock();
    check(Set.of("categories", "products").contains(kind), "Invalid resource");
    conflict(c.db.update("delete from " + kind + " where id=?", id) == 1, "Record unavailable");
    c.audit("Deleted", kind, id);
  }
}
