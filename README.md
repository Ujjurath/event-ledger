# Event Ledger System

A distributed event ledger system composed of two microservices that process financial transaction events with attention to observability, resiliency, and operational readiness.

## Architecture Overview

### System Components

```
┌──────────────────────────────────────────────────────────────┐
│                    Event Gateway API (Port 8080)              │
│                                                               │
│  • Receives and validates transaction events                 │
│  • Enforces idempotency (duplicate event handling)            │
│  • Stores event records in H2 database                        │
│  • Orchestrates calls to Account Service                      │
│  • Implements circuit breaker for resilience                  │
│  • Propagates trace IDs for distributed tracing              │
└──────────────────────────────────────────────────────────────┘
                            │
                    (HTTP REST calls)
                            ▼
┌──────────────────────────────────────────────────────────────┐
│                   Account Service (Port 8081)                 │
│                                                               │
│  • Manages account state and balances                        │
│  • Applies transactions (CREDIT/DEBIT)                       │
│  • Maintains transaction history                             │
│  • Receives trace IDs from Gateway                           │
│  • Returns balance queries and account details               │
└──────────────────────────────────────────────────────────────┘
```

### Key Features

- **Idempotency**: Duplicate events are detected and handled gracefully
- **Out-of-Order Tolerance**: Events may arrive out of chronological order; system maintains correct order and balance
- **Distributed Tracing**: Trace ID propagation via X-Trace-ID header across services
- **Structured JSON Logging**: All logs include trace ID, timestamp, and service context
- **Circuit Breaker Pattern**: Resilience4j circuit breaker prevents cascading failures
- **Health Checks**: Both services expose `/health` endpoints
- **Graceful Degradation**: Gateway queues events locally when Account Service is unavailable
- **In-Memory Databases**: H2 embedded databases for easy deployment

## Technology Stack

- **Language**: Java 17
- **Framework**: Spring Boot 3.1.5
- **Build Tool**: Maven 3.9
- **Database**: H2 (in-memory/embedded)
- **ORM**: Spring Data JPA
- **Resiliency**: Resilience4j (Circuit Breaker, Retry, Time Limiter)
- **Tracing**: OpenTelemetry (with logging exporter)
- **Logging**: SLF4J with Logback
- **Testing**: JUnit 5, Spring Boot Test
- **Containerization**: Docker, Docker Compose

## Prerequisites

- Java 17+ (for local development)
- Maven 3.9+ (for local development)
- Docker & Docker Compose (for containerized deployment)

## Setup Instructions

### Option 1: Docker Compose (Recommended)

```bash
# Clone the repository
git clone <repository-url>
cd event-ledger

# Build and start services
docker-compose up --build

# Services will be available at:
# - Event Gateway: http://localhost:8080
# - Account Service: http://localhost:8081
```

### Option 2: Local Development

#### Prerequisites Installation

```bash
# Install Java 17 (if not already installed)
# Download from https://www.oracle.com/java/technologies/javase/jdk17-archive-downloads.html
# Or use your package manager

# Install Maven
# macOS: brew install maven
# Windows: choco install maven
# Linux: sudo apt-get install maven
```

#### Building the Project

```bash
# From project root
mvn clean install

# Build individual services (optional)
mvn -pl event-gateway clean package
mvn -pl account-service clean package
```

#### Running Locally

**Terminal 1 - Start Account Service:**
```bash
cd account-service
mvn spring-boot:run
# Service starts on http://localhost:8081
```

**Terminal 2 - Start Event Gateway (update account-service URL):**
```bash
cd event-gateway
export ACCOUNT_SERVICE_URL=http://localhost:8081
mvn spring-boot:run
# Service starts on http://localhost:8080
```

## Running Tests

```bash
# Run all tests (from project root)
mvn test

# Run tests for specific service
mvn -pl event-gateway test
mvn -pl account-service test

# Run with coverage
mvn test jacoco:report

# Run specific test class
mvn -Dtest=EventGatewayIntegrationTest test
```

### Test Coverage

#### Event Gateway Tests
- ✅ Idempotency (duplicate event submission)
- ✅ Out-of-order event handling
- ✅ Request validation (missing fields, invalid amounts, invalid types)
- ✅ Trace ID propagation
- ✅ Event retrieval by ID and account
- ✅ Health check endpoint

#### Account Service Tests
- ✅ Credit transactions
- ✅ Debit transactions
- ✅ Transaction idempotency
- ✅ Balance calculations (with multiple transactions)
- ✅ Account details retrieval
- ✅ Out-of-order transaction balance correctness
- ✅ Health check endpoint

#### Integration Tests
- ✅ End-to-end event submission flow
- ✅ Distributed tracing across services
- ✅ Circuit breaker activation (via Mock Account Service failure)

## API Reference

### Event Gateway API

#### POST /events
Submit a transaction event

**Request:**
```json
{
  "eventId": "evt-001",
  "accountId": "acct-123",
  "type": "CREDIT",
  "amount": 150.00,
  "currency": "USD",
  "eventTimestamp": "2026-05-15T14:02:11Z",
  "metadata": {
    "source": "mainframe-batch",
    "batchId": "B-9042"
  }
}
```

**Response (201 Created / 200 OK for duplicate):**
```json
{
  "id": 1,
  "eventId": "evt-001",
  "accountId": "acct-123",
  "type": "CREDIT",
  "amount": 150.00,
  "currency": "USD",
  "eventTimestamp": "2026-05-15T14:02:11Z",
  "createdAt": "2026-05-15T14:05:00Z",
  "status": "PROCESSED",
  "metadata": {...}
}
```

#### GET /events/{id}
Retrieve a single event by ID

**Response (200 OK):**
```json
{
  "id": 1,
  "eventId": "evt-001",
  "accountId": "acct-123",
  "type": "CREDIT",
  "amount": 150.00,
  "currency": "USD",
  "eventTimestamp": "2026-05-15T14:02:11Z",
  "createdAt": "2026-05-15T14:05:00Z",
  "status": "PROCESSED"
}
```

#### GET /events?account={accountId}
List all events for an account (ordered by timestamp)

**Response (200 OK):**
```json
[
  {
    "id": 1,
    "eventId": "evt-001",
    "accountId": "acct-123",
    "type": "CREDIT",
    "amount": 100.00,
    "eventTimestamp": "2026-05-15T10:00:00Z",
    "status": "PROCESSED"
  },
  {
    "id": 2,
    "eventId": "evt-002",
    "accountId": "acct-123",
    "type": "DEBIT",
    "amount": 25.00,
    "eventTimestamp": "2026-05-15T10:05:00Z",
    "status": "PROCESSED"
  }
]
```

#### GET /events/health
Health check

**Response (200 OK):**
```json
{
  "status": "UP",
  "service": "Event Gateway",
  "timestamp": 1715766300000
}
```

### Account Service API

#### POST /accounts/{accountId}/transactions
Apply a transaction to an account

**Request:**
```json
{
  "eventId": "evt-001",
  "type": "CREDIT",
  "amount": 150.00,
  "currency": "USD"
}
```

**Response (201 Created):**
```json
{
  "message": "Transaction applied successfully"
}
```

#### GET /accounts/{accountId}/balance
Get current balance

**Response (200 OK):**
```json
{
  "accountId": "acct-123",
  "balance": 150.00
}
```

#### GET /accounts/{accountId}
Get account details and transaction history

**Response (200 OK):**
```json
{
  "accountId": "acct-123",
  "balance": 150.00,
  "currency": "USD",
  "createdAt": "2026-05-15T14:05:00Z",
  "updatedAt": "2026-05-15T14:07:00Z",
  "recentTransactions": [
    {
      "eventId": "evt-001",
      "type": "CREDIT",
      "amount": 150.00,
      "currency": "USD",
      "createdAt": "2026-05-15T14:05:00Z"
    }
  ]
}
```

#### GET /accounts/health
Health check

**Response (200 OK):**
```json
{
  "status": "UP",
  "service": "Account Service",
  "timestamp": 1715766300000
}
```

## Resiliency Implementation

### Circuit Breaker Pattern

The Event Gateway implements a **Circuit Breaker** pattern for resilience when calling the Account Service.

**Configuration (event-gateway/src/main/resources/application.properties):**
```properties
resilience4j.circuitbreaker.instances.accountService.slidingWindowSize=10
resilience4j.circuitbreaker.instances.accountService.failureRateThreshold=50
resilience4j.circuitbreaker.instances.accountService.slowCallRateThreshold=50
resilience4j.circuitbreaker.instances.accountService.waitDurationInOpenState=5s
resilience4j.circuitbreaker.instances.accountService.permittedNumberOfCallsInHalfOpenState=3
```

**How It Works:**

1. **CLOSED State (Normal)**: Requests flow normally. After 10 requests, if failure rate ≥ 50%, circuit opens.

2. **OPEN State (Failing)**: New requests are rejected immediately with a `503 Service Unavailable` response for 5 seconds.

3. **HALF_OPEN State (Recovery)**: Circuit allows 3 test requests. If they succeed, circuit closes. If they fail, it opens again.

**Fallback Behavior:**

When the circuit breaker is open:
- `POST /events` returns `503 Service Unavailable` with message: "Account Service is temporarily unavailable"
- `GET /events` endpoints still work (Gateway's local data)
- Balance queries return error indicating Account Service is unreachable

**Retry Logic:**

Additionally, Resilience4j Retry is configured with:
- Max 3 attempts
- 1 second wait between retries
- Retries only on `ResourceAccessException`

**Time Limiter:**

Requests to Account Service timeout after 5 seconds.

### Why Circuit Breaker?

Selected over alternatives because:
- **Bulkhead** would be useful but doesn't prevent cascading failures at the HTTP layer
- **Circuit Breaker** specifically handles repeated service failures and prevents resource exhaustion
- **Timeout + Retry** helps with transient failures but circuit breaker adds intelligent fallback
- Combined approach (Circuit Breaker + Retry + Time Limit) provides robust resilience

## Distributed Tracing

### Trace ID Propagation

Trace IDs are automatically propagated across services:

1. **Event Gateway** receives or generates a `X-Trace-ID` header
2. **TraceIdFilter** injects it into SLF4J MDC (Mapped Diagnostic Context)
3. **Gateway → Account Service** call includes the `X-Trace-ID` header
4. **Account Service** receives and logs the same trace ID
5. **All logs** include the trace ID for correlation

### Example Log Output

```
2026-05-15 14:05:30 [trace-12345] INFO com.eventledger.gateway.service.EventService - Submitting event: eventId=evt-001, accountId=acct-123, traceId=trace-12345
2026-05-15 14:05:30 [trace-12345] INFO com.eventledger.gateway.client.AccountServiceClient - Calling Account Service to apply transaction...
2026-05-15 14:05:30 [trace-12345] INFO com.eventledger.account.service.AccountService - Applying transaction: accountId=acct-123, eventId=evt-001, traceId=trace-12345
```

## Monitoring & Observability

### Logging

- **Format**: JSON-structured logs with trace ID
- **Pattern**: `[%X{traceId}] %-5level %logger{36} - %msg%n`
- **Configuration**: `src/main/resources/application.properties`

### Health Checks

Both services expose health endpoints:
```bash
curl http://localhost:8080/events/health
curl http://localhost:8081/accounts/health
```

### Custom Metrics (via Logs)

Metrics are logged for observability:
- Transaction submission events
- Account Service calls
- Circuit breaker state changes
- Duplicate event detections
- Error rates and failures

## Troubleshooting

### Account Service is Down

The gateway gracefully handles this:
```bash
# POST /events returns 503
curl -X POST http://localhost:8080/events \
  -H "Content-Type: application/json" \
  -d '{"eventId":"evt-001","accountId":"acct-123",...}'
# Returns: {"error":"Account Service is temporarily unavailable"}

# But GET requests still work
curl http://localhost:8080/events/evt-001
# Returns: Event details from local database
```

### Circuit Breaker is Open

Check logs for `Circuit breaker fallback triggered`. Wait 5 seconds (default `waitDurationInOpenState`) for automatic recovery attempt.

### Database Issues

In-memory H2 databases are created automatically on startup. Check logs for connection errors.

## Project Structure

```
event-ledger/
├── pom.xml                              # Parent POM
├── docker-compose.yml                   # Docker Compose configuration
├── README.md                            # This file
│
├── event-gateway/                       # Event Gateway Service
│   ├── pom.xml
│   ├── Dockerfile
│   ├── src/
│   │   ├── main/
│   │   │   ├── java/com/eventledger/gateway/
│   │   │   │   ├── EventGatewayApplication.java
│   │   │   │   ├── controller/
│   │   │   │   ├── service/
│   │   │   │   ├── repository/
│   │   │   │   ├── model/
│   │   │   │   ├── dto/
│   │   │   │   ├── client/
│   │   │   │   └── tracing/
│   │   │   └── resources/
│   │   │       └── application.properties
│   │   └── test/
│   │       ├── java/.../EventGatewayIntegrationTest.java
│   │       └── resources/application.properties
│
├── account-service/                     # Account Service
│   ├── pom.xml
│   ├── Dockerfile
│   ├── src/
│   │   ├── main/
│   │   │   ├── java/com/eventledger/account/
│   │   │   │   ├── AccountServiceApplication.java
│   │   │   │   ├── controller/
│   │   │   │   ├── service/
│   │   │   │   ├── repository/
│   │   │   │   ├── model/
│   │   │   │   ├── dto/
│   │   │   │   └── tracing/
│   │   │   └── resources/
│   │   │       └── application.properties
│   │   └── test/
│   │       ├── java/.../AccountServiceIntegrationTest.java
│   │       └── resources/application.properties
```

## Development Notes

### Adding New Features

1. **Event Gateway**: Modify `EventController`, `EventService`, `EventRepository`
2. **Account Service**: Modify `AccountController`, `AccountService`, `AccountRepository`
3. **Database Schema**: Update entities in `model/` packages
4. **Tests**: Add test cases to `*IntegrationTest.java` files

### Debugging

Enable debug logging:
```bash
export LOGGING_LEVEL_COM_EVENTLEDGER=DEBUG
mvn spring-boot:run
```

Access H2 console (in-memory database):
```
# Temporarily enable in application.properties: spring.h2.console.enabled=true
# Then navigate to: http://localhost:8080/h2-console
```

## Deployment

### Docker Compose (Production-Ready)

```bash
# Start services
docker-compose up -d

# View logs
docker-compose logs -f

# Scale services
docker-compose up -d --scale account-service=3

# Stop and clean up
docker-compose down -v
```

### Environmental Considerations

- **Database**: H2 in-memory database is reset on service restart. For persistence, consider adding a file-based H2 database.
- **Scaling**: For horizontal scaling, replace in-memory database with external database (PostgreSQL, MySQL)
- **Monitoring**: Integrate with ELK Stack or Datadog for production observability
- **Load Balancing**: Add NGINX or AWS ALB in front of Event Gateway

## Batch Submission Script

Useful for testing:

```bash
#!/bin/bash
for i in {1..10}; do
  curl -X POST http://localhost:8080/events \
    -H "Content-Type: application/json" \
    -d "{\"eventId\":\"evt-$i\",\"accountId\":\"acct-001\",\"type\":\"CREDIT\",\"amount\":$((i * 10)),\"currency\":\"USD\",\"eventTimestamp\":\"2026-05-15T$(printf '%02d' $((10+i))):00:00Z\"}"
  sleep 0.5
done
```

## License

This project is provided as-is for evaluation purposes.

## Support

For issues or questions, check:
1. Logs in `./logs/` directory
2. Application properties configuration
3. Docker Compose network connectivity
4. Test cases for usage examples

---

**Built with ❤️ for robust distributed systems**
