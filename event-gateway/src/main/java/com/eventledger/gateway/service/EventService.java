package com.eventledger.gateway.service;

import com.eventledger.gateway.client.AccountServiceClient;
import com.eventledger.gateway.dto.EventRequest;
import com.eventledger.gateway.dto.EventResponse;
import com.eventledger.gateway.model.Event;
import com.eventledger.gateway.repository.EventRepository;
import com.eventledger.gateway.tracing.TraceContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;

@Service
public class EventService {
    
    private static final Logger logger = LoggerFactory.getLogger(EventService.class);
    private static final ObjectMapper objectMapper = new ObjectMapper();
    
    private final EventRepository eventRepository;
    private final AccountServiceClient accountServiceClient;
    
    public EventService(EventRepository eventRepository, AccountServiceClient accountServiceClient) {
        this.eventRepository = eventRepository;
        this.accountServiceClient = accountServiceClient;
    }
    
    @Transactional
    public EventResponse submitEvent(EventRequest request) {
        logger.info("Submitting event: eventId={}, accountId={}, traceId={}", 
                   request.getEventId(), request.getAccountId(), TraceContext.getTraceId());
        
        // Validate request
        validateEventRequest(request);
        
        // Check for duplicate (idempotency)
        Optional<Event> existingEvent = eventRepository.findByEventId(request.getEventId());
        if (existingEvent.isPresent()) {
            logger.info("Duplicate event detected: eventId={}, returning existing event", request.getEventId());
            Event event = existingEvent.get();
            event.setStatus(Event.EventStatus.DUPLICATE);
            return convertToResponse(event);
        }
        
        // Create new event
        Event event = new Event(
            request.getEventId(),
            request.getAccountId(),
            Event.TransactionType.valueOf(request.getType().toUpperCase()),
            request.getAmount(),
            request.getCurrency(),
            request.getEventTimestamp()
        );
        
        if (request.getMetadata() != null) {
            try {
                event.setMetadata(objectMapper.writeValueAsString(request.getMetadata()));
            } catch (Exception e) {
                logger.warn("Failed to serialize metadata", e);
            }
        }
        
        event = eventRepository.save(event);
        logger.info("Event stored in database: eventId={}, dbId={}", request.getEventId(), event.getId());
        
        // Call Account Service to apply transaction
        try {
            boolean success = accountServiceClient.applyTransaction(
                request.getAccountId(),
                request.getEventId(),
                request.getType(),
                request.getAmount(),
                request.getCurrency()
            ).join();
            
            if (success) {
                event.setStatus(Event.EventStatus.PROCESSED);
                logger.info("Event processed successfully: eventId={}", request.getEventId());
            } else {
                event.setStatus(Event.EventStatus.FAILED);
                event.setProcessingError("Account Service returned failure");
                logger.warn("Event processing failed: eventId={}", request.getEventId());
            }
        } catch (Exception e) {
            event.setStatus(Event.EventStatus.FAILED);
            event.setProcessingError(e.getMessage());
            logger.error("Error processing event: eventId={}, error={}", request.getEventId(), e.getMessage());
        }
        
        event = eventRepository.save(event);
        return convertToResponse(event);
    }
    
    public EventResponse getEventById(String eventId) {
        logger.info("Fetching event: eventId={}, traceId={}", eventId, TraceContext.getTraceId());
        
        Optional<Event> event = eventRepository.findByEventId(eventId);
        if (!event.isPresent()) {
            logger.warn("Event not found: eventId={}", eventId);
            throw new RuntimeException("Event not found: " + eventId);
        }
        
        return convertToResponse(event.get());
    }
    
    public List<EventResponse> getEventsByAccountId(String accountId) {
        logger.info("Fetching events for account: accountId={}, traceId={}", accountId, TraceContext.getTraceId());
        
        List<Event> events = eventRepository.findByAccountIdOrderByTimestamp(accountId);
        return events.stream()
            .map(this::convertToResponse)
            .collect(Collectors.toList());
    }
    
    private void validateEventRequest(EventRequest request) {
        if (request.getEventId() == null || request.getEventId().isEmpty()) {
            throw new IllegalArgumentException("eventId is required");
        }
        if (request.getAccountId() == null || request.getAccountId().isEmpty()) {
            throw new IllegalArgumentException("accountId is required");
        }
        if (request.getType() == null || (!request.getType().equals("CREDIT") && !request.getType().equals("DEBIT"))) {
            throw new IllegalArgumentException("type must be CREDIT or DEBIT");
        }
        if (request.getAmount() == null || request.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("amount must be greater than 0");
        }
        if (request.getCurrency() == null || request.getCurrency().isEmpty()) {
            throw new IllegalArgumentException("currency is required");
        }
        if (request.getEventTimestamp() == null) {
            throw new IllegalArgumentException("eventTimestamp is required");
        }
    }
    
    private EventResponse convertToResponse(Event event) {
        Map<String, Object> metadata = null;
        if (event.getMetadata() != null) {
            try {
                metadata = objectMapper.readValue(event.getMetadata(), Map.class);
            } catch (Exception e) {
                logger.warn("Failed to deserialize metadata", e);
            }
        }
        
        return new EventResponse(
            event.getId(),
            event.getEventId(),
            event.getAccountId(),
            event.getType().toString(),
            event.getAmount(),
            event.getCurrency(),
            event.getEventTimestamp(),
            event.getCreatedAt(),
            event.getStatus().toString(),
            metadata,
            event.getProcessingError()
        );
    }
}
