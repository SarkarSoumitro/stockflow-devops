package com.stockflow.auth;

import static com.stockflow.Core.*;

import com.stockflow.Core;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.security.*;
import java.time.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.*;
import org.springframework.http.*;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1")
@Transactional
@lombok.RequiredArgsConstructor
@org.springframework.core.annotation.Order(1)
public class Auth implements ApplicationRunner {
  private final Core c;
  private final Accounts accounts;
  private final BCryptPasswordEncoder passwords;
  private final JwtEncoder encoder;

  @Value("${ADMIN_EMAIL}")
  String email;

  @Value("${ADMIN_PASSWORD}")
  String password;

  @Value("${JWT_ACCESS_EXPIRATION:900}")
  long access;

  @Value("${JWT_REFRESH_EXPIRATION:604800}")
  long refresh;

  @Value("${COOKIE_SECURE:false}")
  boolean secure;

  public void run(ApplicationArguments args) {
    c.lock();
    if (!c.exists("select 1 from users where role='ADMIN'")) {
      check(email.matches("[^@ ]+@[^@ ]+"), "Set ADMIN_EMAIL");
      create(new Person("Administrator", email, "ADMIN", true, password));
    }
  }

  String hash(String value) {
    check(
        value != null && !value.isBlank() && value.length() >= 12 && value.getBytes().length <= 72,
        "Use 12 or more characters, up to 72 bytes");
    return passwords.encode(value);
  }

  long create(Person p) {
    return c.id(
        "insert into users(name,email,role,active,password_hash) values(?,?,?,?,?) returning id",
        p.name,
        p.email.toLowerCase(Locale.ROOT),
        p.role,
        p.active,
        hash(p.password));
  }

  record Person(
      @NotBlank @Size(max = 100) String name,
      @NotBlank @Email @Size(max = 254) String email,
      @NotNull @Pattern(regexp = "ADMIN|STAFF|MANAGER") String role,
      @NotNull Boolean active,
      String password) {}

  record Login(@Email @NotBlank String email, @NotBlank @Size(max = 72) String password) {}

  record Profile(@NotBlank @Size(max = 100) String name, String currentPassword, String password) {}

  @GetMapping("/health")
  public Map<String, String> health() {
    c.id("select 1");
    return Map.of("status", "UP");
  }

  @PostMapping("/users")
  public Map<?, ?> add(@Valid @RequestBody Person p) {
    c.lock();
    long id = create(p);
    c.audit("Created", "users", id);
    return Map.of("id", id);
  }

  @PutMapping("/users/{id}")
  public Map<?, ?> edit(@PathVariable long id, @Valid @RequestBody Person p) {
    c.lock();
    check(id != c.actor(), "Edit your own profile separately");
    c.one("select id from users where id=? for update", id);
    c.db.update(
        "update users set name=?,email=?,role=?,active=?,revision=revision+1 where id=?",
        p.name,
        p.email.toLowerCase(Locale.ROOT),
        p.role,
        p.active,
        id);
    revoke(id);
    c.audit(p.active ? "Enabled or updated" : "Disabled", "users", id);
    return Map.of("id", id);
  }

  void revoke(long id) {
    c.db.update("delete from refresh_tokens where user_id=?", id);
  }

  @GetMapping("/auth/me")
  public Map<?, ?> me() {
    return info(c.actor());
  }

  Map<?, ?> info(long id) {
    var m = c.one("select id,name,email,role from users where id=?", id);
    m.put("currency", c.currency);
    m.put("zone", c.zone);
    return m;
  }

  @PutMapping("/auth/me")
  public Map<?, ?> profile(@Valid @RequestBody Profile p) {
    c.lock();
    long id = c.actor();
    if (p.password != null && !p.password.isEmpty()) {
      check(
          p.currentPassword != null
              && passwords.matches(
                  p.currentPassword, accounts.findById(id).orElseThrow().getPasswordHash()),
          "Incorrect current password");
      c.db.update(
          "update users set password_hash=?,revision=revision+1 where id=?", hash(p.password), id);
      revoke(id);
    }
    c.db.update("update users set name=? where id=?", p.name, id);
    return info(id);
  }

  ResponseStatusException unauthorized() {
    return new ResponseStatusException(
        HttpStatus.UNAUTHORIZED, "Invalid credentials or expired session");
  }

  String digest(String raw) {
    try {
      return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(raw.getBytes()));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }

  void cookie(HttpServletResponse res, String raw, long age) {
    res.addHeader(
        "Set-Cookie",
        ResponseCookie.from("sf", raw)
            .httpOnly(true)
            .sameSite("Strict")
            .secure(secure)
            .path("/api/v1/auth")
            .maxAge(age)
            .build()
            .toString());
    res.setHeader("Cache-Control", "no-store");
  }

  Map<?, ?> issue(Account a, HttpServletResponse res) {
    var now = Instant.now();
    var claims =
        JwtClaimsSet.builder()
            .subject(a.getId().toString())
            .issuedAt(now)
            .expiresAt(now.plusSeconds(access))
            .claim("rev", a.getRevision())
            .claim("role", a.getRole())
            .id(UUID.randomUUID().toString())
            .build();
    var token =
        encoder
            .encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(), claims))
            .getTokenValue();
    String raw = UUID.randomUUID().toString() + UUID.randomUUID();
    c.db.update("delete from refresh_tokens where expires<=now()");
    c.db.update(
        "insert into refresh_tokens values(?,?,?)",
        digest(raw),
        a.getId(),
        java.sql.Timestamp.from(now.plusSeconds(refresh)));
    cookie(res, raw, refresh);
    return Map.of("accessToken", token, "user", info(a.getId()));
  }

  @PostMapping(value = "/auth/login", headers = "X-StockFlow=1")
  public Map<?, ?> login(@Valid @RequestBody Login l, HttpServletResponse res) {
    c.lock();
    return issue(
        accounts
            .findByEmail(l.email.toLowerCase(Locale.ROOT))
            .filter(
                a ->
                    a.isActive()
                        && l.password.getBytes().length <= 72
                        && passwords.matches(l.password, a.getPasswordHash()))
            .orElseThrow(this::unauthorized),
        res);
  }

  @PostMapping(value = "/auth/refresh", headers = "X-StockFlow=1")
  public Map<?, ?> renew(@CookieValue(defaultValue = "") String sf, HttpServletResponse res) {
    c.lock();
    var ids =
        c.db.queryForList(
            "delete from refresh_tokens where hash=? and expires>now() returning user_id",
            Long.class,
            digest(sf));
    if (ids.isEmpty()) throw unauthorized();
    return issue(
        accounts.findById(ids.getFirst()).filter(Account::isActive).orElseThrow(this::unauthorized),
        res);
  }

  @PostMapping(value = "/auth/logout", headers = "X-StockFlow=1")
  public void logout(@CookieValue(defaultValue = "") String sf, HttpServletResponse res) {
    c.lock();
    for (long id :
        c.db.queryForList(
            "select user_id from refresh_tokens where hash=?", Long.class, digest(sf))) {
      c.db.update("update users set revision=revision+1 where id=?", id);
      revoke(id);
    }
    cookie(res, "", 0);
  }
}
