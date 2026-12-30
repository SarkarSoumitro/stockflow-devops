package com.stockflow.telemetry;

import io.micrometer.core.instrument.*;
import io.opentelemetry.api.trace.*;
import java.sql.SQLException;
import java.util.List;
import javax.sql.DataSource;
import net.ttddyy.dsproxy.*;
import net.ttddyy.dsproxy.listener.QueryExecutionListener;
import net.ttddyy.dsproxy.support.ProxyDataSourceBuilder;
import org.springframework.context.annotation.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.TransactionAwareDataSourceProxy;

@Configuration
public class DatabaseMetrics {
  @Bean
  JdbcTemplate tracedJdbc(DataSource pool, Telemetry telemetry) {
    // Reuse the connection bound by Spring's transaction manager, including on rollback.
    var source = new TransactionAwareDataSourceProxy(pool);
    var listener = new QueryExecutionListener() {
      private final ThreadLocal<Span> current = new ThreadLocal<>();
      public void beforeQuery(ExecutionInfo info,List<QueryInfo> queries) {
        if(Span.current().getSpanContext().isValid())
          current.set(telemetry.tracer.spanBuilder("PostgreSQL query")
            .setSpanKind(SpanKind.CLIENT).setAttribute("db.system.name","postgresql").startSpan());
      }
      public void afterQuery(ExecutionInfo info,List<QueryInfo> queries) {
        Span span=current.get();
        current.remove();
        if(span==null)return;
        if(!info.isSuccess())span.setStatus(StatusCode.ERROR);
        span.end();
      }
    };
    return new JdbcTemplate(ProxyDataSourceBuilder.create(source).listener(listener).build());
  }

  @Bean
  io.micrometer.core.instrument.binder.MeterBinder business(DataSource pool) {
    return registry -> {
      Gauge.builder("stockflow.database.up",pool,p -> {
        try(var connection=p.getConnection()){ return connection.isValid(2)?1:0; }
        catch(SQLException e){return 0;}
      }).register(registry);
      for(String state:List.of("LOW_STOCK","OUT_OF_STOCK")){
        Gauge.builder("stockflow.inventory.products",pool,p -> {
          try(var conn=p.getConnection();var query=conn.prepareStatement(
              "select count(*) from balances where status=?")){
            query.setString(1,state);
            try(var row=query.executeQuery()){row.next();return row.getLong(1);}
          }catch(SQLException e){return Double.NaN;}
        }).tag("state",state).register(registry);
      }
    };
  }
}
