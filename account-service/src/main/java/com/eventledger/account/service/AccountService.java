package com.eventledger.account.service;

import com.eventledger.account.dto.AccountResponse;
import com.eventledger.account.dto.TransactionRequest;
import com.eventledger.account.dto.TransactionResponse;
import com.eventledger.account.model.Account;
import com.eventledger.account.model.Transaction;
import com.eventledger.account.repository.AccountRepository;
import com.eventledger.account.repository.TransactionRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class AccountService {
    
    private static final Logger logger = LoggerFactory.getLogger(AccountService.class);
    private static final String TRACE_ID_KEY = "traceId";
    
    private final AccountRepository accountRepository;
    private final TransactionRepository transactionRepository;
    
    public AccountService(AccountRepository accountRepository, TransactionRepository transactionRepository) {
        this.accountRepository = accountRepository;
        this.transactionRepository = transactionRepository;
    }
    
    @Transactional
    public void applyTransaction(String accountId, TransactionRequest request) {
        String traceId = MDC.get(TRACE_ID_KEY);
        logger.info("Applying transaction: accountId={}, eventId={}, type={}, amount={}, traceId={}",
                   accountId, request.getEventId(), request.getType(), request.getAmount(), traceId);
        
        // Check for duplicate transaction (idempotency)
        Optional<Transaction> existingTx = transactionRepository.findByEventId(request.getEventId());
        if (existingTx.isPresent()) {
            logger.info("Duplicate transaction detected: eventId={}, traceId={}", request.getEventId(), traceId);
            return; // Already processed, ignore
        }
        
        // Get or create account
        Account account = accountRepository.findByAccountId(accountId)
            .orElseGet(() -> {
                Account newAccount = new Account(accountId);
                newAccount.setCurrency(request.getCurrency());
                Account saved = accountRepository.save(newAccount);
                logger.info("Created new account: accountId={}, traceId={}", accountId, traceId);
                return saved;
            });
        
        // Apply transaction
        Transaction transaction = new Transaction(
            request.getEventId(),
            accountId,
            Transaction.TransactionType.valueOf(request.getType().toUpperCase()),
            request.getAmount(),
            request.getCurrency()
        );
        
        if ("CREDIT".equalsIgnoreCase(request.getType())) {
            account.setBalance(account.getBalance().add(request.getAmount()));
            logger.info("Applied CREDIT: accountId={}, amount={}, newBalance={}, traceId={}",
                       accountId, request.getAmount(), account.getBalance(), traceId);
        } else if ("DEBIT".equalsIgnoreCase(request.getType())) {
            account.setBalance(account.getBalance().subtract(request.getAmount()));
            logger.info("Applied DEBIT: accountId={}, amount={}, newBalance={}, traceId={}",
                       accountId, request.getAmount(), account.getBalance(), traceId);
        }
        
        // Save changes
        accountRepository.save(account);
        transactionRepository.save(transaction);
        
        logger.info("Transaction applied successfully: eventId={}, accountId={}, newBalance={}, traceId={}",
                   request.getEventId(), accountId, account.getBalance(), traceId);
    }
    
    public BigDecimal getBalance(String accountId) {
        String traceId = MDC.get(TRACE_ID_KEY);
        logger.info("Fetching balance: accountId={}, traceId={}", accountId, traceId);
        
        Optional<Account> account = accountRepository.findByAccountId(accountId);
        if (!account.isPresent()) {
            logger.warn("Account not found: accountId={}, traceId={}", accountId, traceId);
            throw new RuntimeException("Account not found: " + accountId);
        }
        
        return account.get().getBalance();
    }
    
    public AccountResponse getAccountDetails(String accountId) {
        String traceId = MDC.get(TRACE_ID_KEY);
        logger.info("Fetching account details: accountId={}, traceId={}", accountId, traceId);
        
        Optional<Account> accountOpt = accountRepository.findByAccountId(accountId);
        if (!accountOpt.isPresent()) {
            logger.warn("Account not found: accountId={}, traceId={}", accountId, traceId);
            throw new RuntimeException("Account not found: " + accountId);
        }
        
        Account account = accountOpt.get();
        List<Transaction> transactions = transactionRepository.findByAccountIdOrderByCreatedAt(accountId);
        
        List<TransactionResponse> txResponses = transactions.stream()
            .map(tx -> new TransactionResponse(
                tx.getEventId(),
                tx.getType().toString(),
                tx.getAmount(),
                tx.getCurrency(),
                tx.getCreatedAt()
            ))
            .collect(Collectors.toList());
        
        return new AccountResponse(
            account.getAccountId(),
            account.getBalance(),
            account.getCurrency(),
            account.getCreatedAt(),
            account.getUpdatedAt(),
            txResponses
        );
    }
}
