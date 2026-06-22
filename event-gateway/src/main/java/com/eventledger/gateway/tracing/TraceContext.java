package com.eventledger.gateway.tracing;

import io.opentelemetry.api.trace.Span;
import io.opentelemetry.api.trace.Tracer;
import io.opentelemetry.context.Context;
import org.slf4j.MDC;
import org.springframework.stereotype.Component;
import java.util.UUID;

@Component
public class TraceContext {
    
    public static final String TRACE_ID_HEADER = "X-Trace-ID";
    public static final String TRACE_ID_MDC_KEY = "traceId";
    
    public static String getOrCreateTraceId() {
        String traceId = MDC.get(TRACE_ID_MDC_KEY);
        if (traceId == null) {
            traceId = UUID.randomUUID().toString();
            MDC.put(TRACE_ID_MDC_KEY, traceId);
        }
        return traceId;
    }
    
    public static void setTraceId(String traceId) {
        MDC.put(TRACE_ID_MDC_KEY, traceId);
    }
    
    public static String getTraceId() {
        return MDC.get(TRACE_ID_MDC_KEY);
    }
    
    public static void clearTraceId() {
        MDC.remove(TRACE_ID_MDC_KEY);
    }
    
    public static void transferTraceContext(java.net.http.HttpRequest.Builder builder) {
        String traceId = getTraceId();
        if (traceId != null) {
            builder.header(TRACE_ID_HEADER, traceId);
        }
    }
}
