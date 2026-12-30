package com.stockflow.telemetry;

import io.opentelemetry.api.common.*;
import io.opentelemetry.api.logs.*;
import io.opentelemetry.api.trace.*;
import io.opentelemetry.context.Context;
import io.opentelemetry.exporter.otlp.http.logs.OtlpHttpLogRecordExporter;
import io.opentelemetry.exporter.otlp.http.trace.OtlpHttpSpanExporter;
import io.opentelemetry.sdk.logs.SdkLoggerProvider;
import io.opentelemetry.sdk.logs.export.BatchLogRecordProcessor;
import io.opentelemetry.sdk.resources.Resource;
import io.opentelemetry.sdk.trace.SdkTracerProvider;
import io.opentelemetry.sdk.trace.export.BatchSpanProcessor;
import java.time.Duration;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class Telemetry implements AutoCloseable {
  private final SdkTracerProvider traces;
  private final SdkLoggerProvider logs;
  final Tracer tracer;
  final Logger logger;

  public Telemetry(@Value("${STOCKFLOW_OTLP:}") String endpoint) {
    var resource = Resource.create(Attributes.of(AttributeKey.stringKey("service.name"),"stockflow"));
    var spans = SdkTracerProvider.builder().setResource(resource);
    var events = SdkLoggerProvider.builder().setResource(resource);
    if (!endpoint.isBlank()) {
      var timeout = Duration.ofSeconds(2);
      spans.addSpanProcessor(BatchSpanProcessor.builder(OtlpHttpSpanExporter.builder()
          .setEndpoint(endpoint+"/v1/traces").setTimeout(timeout).build()).setMaxQueueSize(1024).build());
      events.addLogRecordProcessor(BatchLogRecordProcessor.builder(OtlpHttpLogRecordExporter.builder()
          .setEndpoint(endpoint+"/v1/logs").setTimeout(timeout).build()).setMaxQueueSize(1024).build());
    }
    traces = spans.build();
    logs = events.build();
    tracer = traces.get("stockflow");
    logger = logs.get("stockflow");
  }

  void emit(String body, int status) {
    logger.logRecordBuilder().setContext(Context.current()).setBody(body)
      .setSeverity(status >= 500 ? Severity.ERROR : status >= 400 ? Severity.WARN : Severity.INFO).emit();
  }

  public void close() {
    logs.close();
    traces.close();
  }
}
