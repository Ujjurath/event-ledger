package com.eventledger.gateway.client;

import com.eventledger.gateway.tracing.TraceContext;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import io.github.resilience4j.timelimiter.annotation.TimeLimiter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.client.RestClientException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

@Component
public class AccountServiceClient {
    
    private static final Logger logger = LoggerFactory.getLogger(AccountServiceClient.class);
    
    @Value("${account-service.url:http://localhost:8081}")
    private String accountServiceUrl;
    
    private final RestTemplate restTemplate;
    
    public AccountServiceClient(RestTemplate restTemplate) {
        this.restTemplate = restTemplate;
    }
    
    @CircuitBreaker(name = "accountService", fallbackMethod = "applyTransactionFallback")
    @Retry(name = "accountService")
    @TimeLimiter(name = "accountService")
    public CompletableFuture<Boolean> applyTransaction(String accountId, String eventId, 
                                                       String type, Object amount, String currency) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                String url = accountServiceUrl + "/accounts/" + accountId + "/transactions";
                
                Map<String, Object> request = new HashMap<>();
                request.put("eventId", eventId);
                request.put("type", type);
                request.put("amount", amount);
                request.put("currency", currency);
                
                HttpHeaders headers = new HttpHeaders();
                headers.set("Content-Type", "application/json");
                headers.set(TraceContext.TRACE_ID_HEADER, TraceContext.getTraceId());
                
                HttpEntity<Map<String, Object>> entity = new HttpEntity<>(request, headers);
                
                logger.info("Calling Account Service to apply transaction for account={}, eventId={}, traceId={}",
                           accountId, eventId, TraceContext.getTraceId());
                
                ResponseEntity<String> response = restTemplate.exchange(
                    url, HttpMethod.POST, entity, String.class
                );
                
                boolean success = response.getStatusCode().is2xxSuccessful();
                logger.info("Account Service transaction applied successfully. StatusCode={}", response.getStatusCode());
                return success;
                
            } catch (RestClientException e) {
                logger.error("Error calling Account Service for account={}, eventId={}, error={}",
                           accountId, eventId, e.getMessage());
                throw new RuntimeException("Account Service call failed", e);
            }
        });
    }
    
    public CompletableFuture<Boolean> applyTransactionFallback(String accountId, String eventId,
                                                               String type, Object amount, String currency, 
                                                               Exception ex) {
        logger.warn("Circuit breaker fallback triggered for account={}, eventId={}, reason={}",
                   accountId, eventId, ex.getMessage());
        return CompletableFuture.failedFuture(
            new RuntimeException("Account Service is unavailable. Circuit breaker is open.", ex)
        );
    }
}
