package com.stockflow;

import static org.springframework.http.HttpStatus.*;

import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
@lombok.RequiredArgsConstructor
@lombok.extern.slf4j.Slf4j
public class Core {
  public final JdbcTemplate db;

  @Value("${APP_TIMEZONE:Asia/Dhaka}")
  public String zone;

  @Value("${APP_CURRENCY:BDT}")
  public String currency;

  public LocalDate today() {
    return LocalDate.now(ZoneId.of(zone));
  }

  public long actor() {
    return Long.parseLong(SecurityContextHolder.getContext().getAuthentication().getName());
  }

  public static void check(boolean ok, String msg) {
    if (!ok) throw new ResponseStatusException(BAD_REQUEST, msg);
  }

  public static void conflict(boolean ok, String msg) {
    if (!ok) throw new ResponseStatusException(CONFLICT, msg);
  }

  public long id(String sql, Object... args) {
    return db.queryForObject(sql, Long.class, args);
  }

  public boolean exists(String sql, Object... args) {
    return db.queryForObject("select exists(" + sql + ")", Boolean.class, args);
  }

  public Map<String, Object> one(String sql, Object... args) {
    var rows = db.queryForList(sql, args);
    if (rows.isEmpty()) throw new ResponseStatusException(NOT_FOUND, "Record unavailable");
    return rows.getFirst();
  }

  public void audit(String action, String type, long id) {
    db.update(
        "insert into activities(user_id,action,resource,resource_id,description) values(?,?,?,?,?)",
        actor(),
        action,
        type,
        id,
        action + " " + type + " #" + id);
    log.info("actor={} action={} resource={} id={}", actor(), action, type, id);
  }

  public void lock() {
    db.execute("select pg_advisory_xact_lock(371924)");
  }
}
