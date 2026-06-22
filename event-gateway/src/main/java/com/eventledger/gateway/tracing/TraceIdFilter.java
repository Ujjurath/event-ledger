package com.eventledger.gateway.tracing;

import jakarta.servlet.*;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;
import java.io.IOException;

@Component
public class TraceIdFilter implements Filter {
    
    @Override
    public void doFilter(ServletRequest request, ServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        HttpServletRequest httpRequest = (HttpServletRequest) request;
        
        String traceId = httpRequest.getHeader(TraceContext.TRACE_ID_HEADER);
        if (traceId == null || traceId.isEmpty()) {
            traceId = TraceContext.getOrCreateTraceId();
        } else {
            TraceContext.setTraceId(traceId);
        }
        
        try {
            chain.doFilter(request, response);
        } finally {
            TraceContext.clearTraceId();
        }
    }
}
