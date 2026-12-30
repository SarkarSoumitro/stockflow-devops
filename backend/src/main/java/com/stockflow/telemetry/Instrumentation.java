package com.stockflow.telemetry;

import io.micrometer.core.instrument.MeterRegistry;
import io.opentelemetry.api.trace.*;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.*;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.*;
import java.util.concurrent.TimeUnit;

@Component
@Aspect
@lombok.RequiredArgsConstructor
public class Instrumentation {
  private final Telemetry telemetry;
  private final MeterRegistry registry;


  @Around("within(com.stockflow.inventory.Orders) || within(com.stockflow.inventory.Inventory) || within(com.stockflow.report.Queries) || within(com.stockflow.auth.Auth) || within(com.stockflow.catalog.Catalog)")
  public Object operation(ProceedingJoinPoint call) throws Throwable {
    if(!Span.current().getSpanContext().isValid()) return call.proceed();
    String name=call.getSignature().getDeclaringType().getSimpleName()+"."+call.getSignature().getName();
    Span span=telemetry.tracer.spanBuilder(name).startSpan();
    long start=System.nanoTime();
    String result="success";
    try(var scope=span.makeCurrent()){
      return call.proceed();
    } catch(Throwable e){
      result="failure";
      String type=e.getClass().getSimpleName();
      span.setAttribute("error.type",type).setStatus(StatusCode.ERROR);
      if(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attr)
        attr.getRequest().setAttribute("stockflow.error",type);
      throw e;
    } finally {
      span.end();
      registry.timer("stockflow.operation","operation",name,"result",result)
        .record(System.nanoTime()-start,TimeUnit.NANOSECONDS);
    }
  }
}
