package com.eventledger.gateway.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Map;

public class EventResponse {
    @JsonProperty("id")
    private Long id;

    @JsonProperty("eventId")
    private String eventId;

    @JsonProperty("accountId")
    private String accountId;

    @JsonProperty("type")
    private String type;

    @JsonProperty("amount")
    private BigDecimal amount;

    @JsonProperty("currency")
    private String currency;

    @JsonProperty("eventTimestamp")
    private Instant eventTimestamp;

    @JsonProperty("createdAt")
    private Instant createdAt;

    @JsonProperty("status")
    private String status;

    @JsonProperty("metadata")
    private Map<String, Object> metadata;

    @JsonProperty("processingError")
    private String processingError;

    // Constructors
    public EventResponse() {}

    public EventResponse(Long id, String eventId, String accountId, String type,
                        BigDecimal amount, String currency, Instant eventTimestamp,
                        Instant createdAt, String status, Map<String, Object> metadata,
                        String processingError) {
        this.id = id;
        this.eventId = eventId;
        this.accountId = accountId;
        this.type = type;
        this.amount = amount;
        this.currency = currency;
        this.eventTimestamp = eventTimestamp;
        this.createdAt = createdAt;
        this.status = status;
        this.metadata = metadata;
        this.processingError = processingError;
    }

    // Getters and Setters
    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public String getEventId() { return eventId; }
    public void setEventId(String eventId) { this.eventId = eventId; }

    public String getAccountId() { return accountId; }
    public void setAccountId(String accountId) { this.accountId = accountId; }

    public String getType() { return type; }
    public void setType(String type) { this.type = type; }

    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }

    public String getCurrency() { return currency; }
    public void setCurrency(String currency) { this.currency = currency; }

    public Instant getEventTimestamp() { return eventTimestamp; }
    public void setEventTimestamp(Instant eventTimestamp) { this.eventTimestamp = eventTimestamp; }

    public Instant getCreatedAt() { return createdAt; }
    public void setCreatedAt(Instant createdAt) { this.createdAt = createdAt; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public Map<String, Object> getMetadata() { return metadata; }
    public void setMetadata(Map<String, Object> metadata) { this.metadata = metadata; }

    public String getProcessingError() { return processingError; }
    public void setProcessingError(String processingError) { this.processingError = processingError; }
}
