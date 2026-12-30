package com.stockflow.telemetry;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class RequestTelemetryTest {
  @Test
  void routesExcludeIdentifiersAndUnknownInput() {
    assertEquals("/api/v1/sales/{id}/complete", RequestTelemetry.route("/api/v1/sales/123/complete"));
    assertEquals("/api/v1/other", RequestTelemetry.route("/api/v1/customers/private@example.org"));
    assertEquals("/api/v1/other", RequestTelemetry.route("/api/v1/reports/user-supplied"));
    assertEquals("/api/v1/other", RequestTelemetry.route("/api/v1/missing"));
  }

  @Test
  void distinguishPostingFromDraftAndConfirmation() {
    assertEquals("sale_complete", RequestTelemetry.operation("POST", "/api/v1/sales/{id}/complete"));
    assertEquals("purchase_receive", RequestTelemetry.operation("POST", "/api/v1/purchases/{id}/receive"));
    assertNull(RequestTelemetry.operation("GET", "/api/v1/products"));
    assertNull(RequestTelemetry.operation("POST", "/api/v1/sales/{id}/confirm"));
  }
}
