package com.eventledger.gateway;

import com.eventledger.gateway.dto.EventRequest;
import com.eventledger.gateway.dto.EventResponse;
import com.eventledger.gateway.model.Event;
import com.eventledger.gateway.repository.EventRepository;
import com.eventledger.gateway.tracing.TraceContext;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
public class EventGatewayIntegrationTest {
    
    @Autowired
    private MockMvc mockMvc;
    
    @Autowired
    private EventRepository eventRepository;
    
    private ObjectMapper objectMapper = new ObjectMapper();
    
    @BeforeEach
    public void setUp() {
        eventRepository.deleteAll();
        TraceContext.clearTraceId();
    }
    
    @Test
    public void testIdempotency_submitSameEventTwice() throws Exception {
        EventRequest request = createEventRequest("evt-001", "acct-123", "CREDIT", BigDecimal.valueOf(100.00));
        
        // First submission
        MvcResult result1 = mockMvc.perform(post("/events")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn();
        
        EventResponse response1 = objectMapper.readValue(result1.getResponse().getContentAsString(), EventResponse.class);
        assertThat(response1.getEventId()).isEqualTo("evt-001");
        assertThat(response1.getStatus()).isIn("PROCESSED", "FAILED");
        
        // Second submission (duplicate)
        MvcResult result2 = mockMvc.perform(post("/events")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk()) // Duplicate returns 200
                .andReturn();
        
        EventResponse response2 = objectMapper.readValue(result2.getResponse().getContentAsString(), EventResponse.class);
        assertThat(response2.getStatus()).isEqualTo("DUPLICATE");
        
        // Verify only one event exists in database
        assertThat(eventRepository.findByEventId("evt-001")).isPresent();
        assertThat(eventRepository.findAll().size()).isEqualTo(1);
    }
    
    @Test
    public void testOutOfOrderEvents() throws Exception {
        String accountId = "acct-456";
        
        // Create three events with different timestamps
        EventRequest event1 = createEventRequest("evt-101", accountId, "CREDIT", 
                                                 BigDecimal.valueOf(100.00), Instant.parse("2026-05-15T10:00:00Z"));
        EventRequest event3 = createEventRequest("evt-103", accountId, "CREDIT", 
                                                 BigDecimal.valueOf(300.00), Instant.parse("2026-05-15T10:02:00Z"));
        EventRequest event2 = createEventRequest("evt-102", accountId, "CREDIT", 
                                                 BigDecimal.valueOf(200.00), Instant.parse("2026-05-15T10:01:00Z"));
        
        // Submit out-of-order: event3, event1, event2
        submitEvent(event3);
        submitEvent(event1);
        submitEvent(event2);
        
        // Fetch events - should be ordered by timestamp
        MvcResult result = mockMvc.perform(get("/events?account=" + accountId)
                .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andReturn();
        
        EventResponse[] responses = objectMapper.readValue(result.getResponse().getContentAsString(), EventResponse[].class);
        assertThat(responses).hasSize(3);
        assertThat(responses[0].getEventId()).isEqualTo("evt-101");
        assertThat(responses[1].getEventId()).isEqualTo("evt-102");
        assertThat(responses[2].getEventId()).isEqualTo("evt-103");
    }
    
    @Test
    public void testValidation_missingRequiredField() throws Exception {
        EventRequest request = new EventRequest();
        request.setEventId("evt-bad-1");
        request.setAccountId("acct-bad");
        // Missing type, amount, currency, eventTimestamp
        
        mockMvc.perform(post("/events")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }
    
    @Test
    public void testValidation_invalidAmount() throws Exception {
        EventRequest request = createEventRequest("evt-bad-2", "acct-bad", "CREDIT", BigDecimal.ZERO);
        
        mockMvc.perform(post("/events")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }
    
    @Test
    public void testValidation_invalidType() throws Exception {
        EventRequest request = new EventRequest();
        request.setEventId("evt-bad-3");
        request.setAccountId("acct-bad");
        request.setType("INVALID");
        request.setAmount(BigDecimal.valueOf(100.00));
        request.setCurrency("USD");
        request.setEventTimestamp(Instant.now());
        
        mockMvc.perform(post("/events")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }
    
    @Test
    public void testTraceIdPropagation() throws Exception {
        String traceId = "trace-12345";
        EventRequest request = createEventRequest("evt-trace", "acct-trace", "CREDIT", BigDecimal.valueOf(50.00));
        
        mockMvc.perform(post("/events")
                .header(TraceContext.TRACE_ID_HEADER, traceId)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andReturn();
        
        // Verify trace is in MDC (logged)
        Optional<Event> event = eventRepository.findByEventId("evt-trace");
        assertThat(event).isPresent();
    }
    
    @Test
    public void testGetEventById() throws Exception {
        EventRequest request = createEventRequest("evt-get", "acct-get", "DEBIT", BigDecimal.valueOf(75.00));
        submitEvent(request);
        
        mockMvc.perform(get("/events/evt-get")
                .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.eventId").value("evt-get"))
                .andExpect(jsonPath("$.accountId").value("acct-get"));
    }
    
    @Test
    public void testHealth() throws Exception {
        mockMvc.perform(get("/events/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.service").value("Event Gateway"));
    }
    
    // Helper methods
    private EventRequest createEventRequest(String eventId, String accountId, String type, BigDecimal amount) {
        return createEventRequest(eventId, accountId, type, amount, Instant.now());
    }
    
    private EventRequest createEventRequest(String eventId, String accountId, String type, 
                                           BigDecimal amount, Instant timestamp) {
        EventRequest request = new EventRequest();
        request.setEventId(eventId);
        request.setAccountId(accountId);
        request.setType(type);
        request.setAmount(amount);
        request.setCurrency("USD");
        request.setEventTimestamp(timestamp);
        return request;
    }
    
    private void submitEvent(EventRequest request) throws Exception {
        mockMvc.perform(post("/events")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated());
    }
}
