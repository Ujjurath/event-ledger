package com.eventledger.account;

import com.eventledger.account.dto.TransactionRequest;
import com.eventledger.account.model.Account;
import com.eventledger.account.repository.AccountRepository;
import com.eventledger.account.repository.TransactionRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
public class AccountServiceIntegrationTest {
    
    @Autowired
    private MockMvc mockMvc;
    
    @Autowired
    private AccountRepository accountRepository;
    
    @Autowired
    private TransactionRepository transactionRepository;
    
    private ObjectMapper objectMapper = new ObjectMapper();
    
    @BeforeEach
    public void setUp() {
        accountRepository.deleteAll();
        transactionRepository.deleteAll();
    }
    
    @Test
    public void testApplyCredit() throws Exception {
        String accountId = "acct-001";
        String eventId = "evt-credit-001";
        BigDecimal amount = BigDecimal.valueOf(100.00);
        
        TransactionRequest request = createTransactionRequest(eventId, "CREDIT", amount);
        
        mockMvc.perform(post("/accounts/" + accountId + "/transactions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated());
        
        // Verify account balance
        Optional<Account> account = accountRepository.findByAccountId(accountId);
        assertThat(account).isPresent();
        assertThat(account.get().getBalance()).isEqualByComparingTo(amount);
    }
    
    @Test
    public void testApplyDebit() throws Exception {
        String accountId = "acct-002";
        
        // First apply a credit
        TransactionRequest creditRequest = createTransactionRequest("evt-credit-002", "CREDIT", BigDecimal.valueOf(200.00));
        mockMvc.perform(post("/accounts/" + accountId + "/transactions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(creditRequest)))
                .andExpect(status().isCreated());
        
        // Then apply a debit
        TransactionRequest debitRequest = createTransactionRequest("evt-debit-002", "DEBIT", BigDecimal.valueOf(50.00));
        mockMvc.perform(post("/accounts/" + accountId + "/transactions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(debitRequest)))
                .andExpect(status().isCreated());
        
        // Verify account balance
        Optional<Account> account = accountRepository.findByAccountId(accountId);
        assertThat(account).isPresent();
        assertThat(account.get().getBalance()).isEqualByComparingTo(BigDecimal.valueOf(150.00));
    }
    
    @Test
    public void testIdempotency_duplicateTransaction() throws Exception {
        String accountId = "acct-003";
        String eventId = "evt-dup-001";
        BigDecimal amount = BigDecimal.valueOf(75.00);
        
        TransactionRequest request = createTransactionRequest(eventId, "CREDIT", amount);
        
        // First apply
        mockMvc.perform(post("/accounts/" + accountId + "/transactions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated());
        
        // Second apply (duplicate)
        mockMvc.perform(post("/accounts/" + accountId + "/transactions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated());
        
        // Verify only one transaction and balance is correct
        assertThat(transactionRepository.findAll().size()).isEqualTo(1);
        Optional<Account> account = accountRepository.findByAccountId(accountId);
        assertThat(account.get().getBalance()).isEqualByComparingTo(amount);
    }
    
    @Test
    public void testGetBalance() throws Exception {
        String accountId = "acct-004";
        
        // Create account with transaction
        TransactionRequest request = createTransactionRequest("evt-get-balance", "CREDIT", BigDecimal.valueOf(123.45));
        mockMvc.perform(post("/accounts/" + accountId + "/transactions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated());
        
        // Get balance
        MvcResult result = mockMvc.perform(get("/accounts/" + accountId + "/balance")
                .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId").value(accountId))
                .andReturn();
        
        String content = result.getResponse().getContentAsString();
        assertThat(content).contains("123.45");
    }
    
    @Test
    public void testGetAccountDetails() throws Exception {
        String accountId = "acct-005";
        
        // Create multiple transactions
        mockMvc.perform(post("/accounts/" + accountId + "/transactions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                    createTransactionRequest("evt-tx-1", "CREDIT", BigDecimal.valueOf(100.00)))))
                .andExpect(status().isCreated());
        
        mockMvc.perform(post("/accounts/" + accountId + "/transactions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(
                    createTransactionRequest("evt-tx-2", "DEBIT", BigDecimal.valueOf(30.00)))))
                .andExpect(status().isCreated());
        
        // Get account details
        mockMvc.perform(get("/accounts/" + accountId)
                .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accountId").value(accountId))
                .andExpect(jsonPath("$.balance").value(70.00))
                .andExpect(jsonPath("$.recentTransactions.length()").value(2));
    }
    
    @Test
    public void testGetBalance_accountNotFound() throws Exception {
        mockMvc.perform(get("/accounts/nonexistent/balance"))
                .andExpect(status().isNotFound());
    }
    
    @Test
    public void testHealth() throws Exception {
        mockMvc.perform(get("/accounts/health"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UP"))
                .andExpect(jsonPath("$.service").value("Account Service"));
    }
    
    @Test
    public void testBalance_outOfOrderTransactions() throws Exception {
        String accountId = "acct-006";
        
        // The Account Service processes in order received, but Account Gateway handles chronological ordering
        // This test verifies that balance is calculated correctly regardless of order
        TransactionRequest tx1 = createTransactionRequest("evt-seq-1", "CREDIT", BigDecimal.valueOf(50.00));
        TransactionRequest tx2 = createTransactionRequest("evt-seq-2", "DEBIT", BigDecimal.valueOf(20.00));
        TransactionRequest tx3 = createTransactionRequest("evt-seq-3", "CREDIT", BigDecimal.valueOf(30.00));
        
        mockMvc.perform(post("/accounts/" + accountId + "/transactions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(tx1))).andExpect(status().isCreated());
        mockMvc.perform(post("/accounts/" + accountId + "/transactions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(tx2))).andExpect(status().isCreated());
        mockMvc.perform(post("/accounts/" + accountId + "/transactions")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(tx3))).andExpect(status().isCreated());
        
        // Balance should be: 50 - 20 + 30 = 60
        Optional<Account> account = accountRepository.findByAccountId(accountId);
        assertThat(account.get().getBalance()).isEqualByComparingTo(BigDecimal.valueOf(60.00));
    }
    
    private TransactionRequest createTransactionRequest(String eventId, String type, BigDecimal amount) {
        TransactionRequest request = new TransactionRequest();
        request.setEventId(eventId);
        request.setType(type);
        request.setAmount(amount);
        request.setCurrency("USD");
        return request;
    }
}
