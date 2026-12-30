package com.stockflow;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.stockflow.inventory.Orders;
import java.math.BigDecimal;
import java.util.*;
import org.junit.jupiter.api.Test;

class InventoryTest {
  @Test
  void exactMoney() {
    assertEquals(
        new BigDecimal("0.30"),
        Orders.subtotal(List.of(new Orders.Line(1, 3, new BigDecimal("0.10")))));
  }

  @Test
  void auditRecordsOnlyIdentifiers() {
    var db = mock(org.springframework.jdbc.core.JdbcTemplate.class);
    var core = spy(new Core(db));
    doReturn(5L).when(core).actor();
    core.audit("Received", "purchases", 8);
    verify(db)
        .update(
            "insert into activities(user_id,action,resource,resource_id,description)"
                + " values(?,?,?,?,?)",
            5L,
            "Received",
            "purchases",
            8L,
            "Received purchases #8");
  }
}
