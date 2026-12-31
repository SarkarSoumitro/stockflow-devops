package com.stockflow;

import static org.junit.jupiter.api.Assertions.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import org.springframework.http.HttpMethod;

class AuthenticationTest extends WorkflowFixture {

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
  void invalidCredentialsAndInvalidBearerAreRejected() throws Exception {
    call("GET", "products", null, 401);
    call("POST", "auth/login", Map.of("email", mail, "password", "invalid"), 401);
    token = "invalid";
    call("GET", "auth/me", null, 401);
  }

  @Test
  void staffCannotManageUsersOrAdjustStock() throws Exception {
    login();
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
    call("POST", "adjustments", Map.of(), 403);
    call("GET", "users", null, 403);
    call("GET", "inventory", null, 200);
  }

  @Test
  void disablingUserRevokesSessionAndBlocksLogin() throws Exception {
    login();
    String admin = token;
    var account = new HashMap<String,Object>();
    account.put("name", "Operator");
    account.put("role", "STAFF");
    account.put("active", true);
    account.put("email", "operator@example.test");
    account.put("password", secret);
    var id = call("POST", "users", account, 200).required("id").asLong();
    var credentials = Map.of("email", account.get("email"), "password", secret);
    token = call("POST", "auth/login", credentials, 200).required("accessToken").asText();
    call("PUT", "auth/me", Map.of("name", "Worker"), 200);
    call("PUT", "auth/me", Map.of("name", "Worker", "currentPassword", "wrong",
        "password", UUID.randomUUID().toString()), 400);
    String worker = token;
    token = admin;
    account.remove("password");
    account.put("active", false);
    call("PUT", "users/" + id, account, 200);
    token = worker;
    call("GET", "auth/me", null, 401);
    token = null;
    call("POST", "auth/login", credentials, 401);
  }
}
