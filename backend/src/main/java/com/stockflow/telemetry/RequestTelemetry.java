package com.stockflow.telemetry;

import io.micrometer.core.instrument.MeterRegistry;
import io.opentelemetry.api.trace.*;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.IOException;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@Order(-110)
@lombok.RequiredArgsConstructor
public class RequestTelemetry extends OncePerRequestFilter {
  private final Telemetry telemetry;
  private final MeterRegistry registry;
  private static final Set<String> METHODS = Set.of("GET","POST","PUT","PATCH","DELETE","HEAD","OPTIONS");
  private static final Set<String> ROUTES = Set.of("auth","health","products","categories","customers",
      "warehouses","suppliers","purchases","sales","stock-movements","inventory","adjustments","transfers",
      "users","dashboard","reports","invoices","activities");
  private static final Set<String> ACTIONS = Set.of("login","logout","me","refresh","confirm","cancel","receive",
      "complete","minimum","daily","monthly","sales","purchases","inventory","low","out","warehouse",
      "movements","top","supplier","customer","valuation");
  static String route(String uri) {
    String[] parts = uri.split("/");
    if(parts.length<4 || parts.length>6 || !ROUTES.contains(parts[3])) return "/api/v1/other";
    StringBuilder path=new StringBuilder("/api/v1/").append(parts[3]);
    for(int i=4;i<parts.length;i++){
      if(parts[i].matches("[0-9]+")) path.append("/{id}");
      else if(ACTIONS.contains(parts[i])) path.append("/").append(parts[i]);
      else return "/api/v1/other";
    }
    return path.toString();
  }

  static String operation(String method,String path){
    if(!method.equals("POST"))return null;
    return switch(path){
      case "/api/v1/products" -> "product_create";
      case "/api/v1/purchases/{id}/receive" -> "purchase_receive";
      case "/api/v1/sales/{id}/complete" -> "sale_complete";
      case "/api/v1/adjustments" -> "adjustment";
      case "/api/v1/transfers" -> "transfer";
      default -> null;
    };
  }

  protected boolean shouldNotFilter(HttpServletRequest request) {
    return !request.getRequestURI().startsWith("/api/v1/");
  }

  protected void doFilterInternal(HttpServletRequest request,HttpServletResponse response,FilterChain chain)
      throws ServletException, IOException {
    String method = METHODS.contains(request.getMethod()) ? request.getMethod() : "OTHER";
    String path = route(request.getRequestURI());
    Span span=telemetry.tracer.spanBuilder(method+" "+path).setSpanKind(SpanKind.SERVER)
        .setAttribute("http.route",path).setAttribute("http.request.method",method).startSpan();
    String id=span.getSpanContext().getTraceId();
    response.setHeader("X-Request-ID",id);
    long start=System.nanoTime();
    try(var scope=span.makeCurrent()) {
      boolean failed=true;
      try {
        chain.doFilter(request,response);
        failed=false;
      } finally {
        int status=failed?500:response.getStatus();
        long elapsed=System.nanoTime()-start;
        span.setAttribute("http.response.status_code",status);
        if(status>=500) span.setStatus(StatusCode.ERROR);
        String operation = operation(method,path);
        if(operation!=null) registry.counter("stockflow.business","operation",operation,"result",status<400?"success":"failure").increment();
        registry.timer("stockflow.api","route",path,"method",method,"status",String.valueOf(status))
          .record(elapsed,TimeUnit.NANOSECONDS);
        String type=Objects.toString(request.getAttribute("stockflow.error"),failed?"UnhandledException":status>=400?"HTTP"+status:"none");
        telemetry.emit(String.format(Locale.ROOT,
          "{\"request_id\":\"%s\",\"method\":\"%s\",\"route\":\"%s\",\"status\":%d,\"duration_ms\":%.3f,\"error\":\"%s\"}",
          id,method,path,status,elapsed/1e6,type),status);
      }
    } finally { span.end(); }
  }
}
