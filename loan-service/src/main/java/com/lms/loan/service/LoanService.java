package com.lms.loan.service;

import com.lms.loan.client.CatalogClient;
import com.lms.loan.exception.BookLockedException;
import com.lms.loan.exception.BookNotAvailableException;
import com.lms.loan.model.BookAvailability;
import com.lms.loan.model.CheckoutRequest;
import com.lms.loan.model.Loan;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Collections;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

@Service
@RequiredArgsConstructor
@Slf4j
public class LoanService {

    private final CatalogClient catalogClient;
    private final StringRedisTemplate redisTemplate;

    @Value("${loan.instance-id}")
    private String instanceId;

    private final List<Loan> loans = new CopyOnWriteArrayList<>();

    public Loan checkoutWithoutLock(CheckoutRequest request) throws InterruptedException {
        BookAvailability availability = catalogClient.getAvailability(request.getIsbn());
        if (availability.getCopies() < 1) {
            throw new BookNotAvailableException(request.getIsbn());
        }
        Thread.sleep(100);
        Loan loan = new Loan(UUID.randomUUID().toString(), request.getMemberId(),
                request.getIsbn(), instanceId);
        loans.add(loan);
        catalogClient.decrementAvailability(request.getIsbn());
        return loan;
    }

    public Loan checkoutWithLock(CheckoutRequest request) {
        String lockKey = "lock:book-" + request.getIsbn();
        String clientId = instanceId + "-" + UUID.randomUUID();
        Boolean acquired = redisTemplate.opsForValue()
                .setIfAbsent(lockKey, clientId, Duration.ofMillis(5000));

        if (Boolean.FALSE.equals(acquired)) {
            log.warn("[{}] Lock not acquired for isbn={} — returning 409", instanceId, request.getIsbn());
            throw new BookLockedException(
                    "Book " + request.getIsbn() + " is currently being processed. Retry shortly.");
        }
        log.info("[{}] Acquired lock {} (clientId: {})", instanceId, lockKey, clientId);
        try {
            BookAvailability availability = catalogClient.getAvailability(request.getIsbn());
            if (availability.getCopies() < 1) {
                throw new BookNotAvailableException(request.getIsbn());
            }
            Thread.sleep(100);
            Loan loan = new Loan(UUID.randomUUID().toString(), request.getMemberId(),
                    request.getIsbn(), instanceId);
            loans.add(loan);
            catalogClient.decrementAvailability(request.getIsbn());
            log.info("[{}] Checkout complete for isbn={} memberId={}", instanceId, request.getIsbn(), request.getMemberId());
            return loan;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Checkout interrupted", e);
        } finally {
            String currentHolder = redisTemplate.opsForValue().get(lockKey);
            if (clientId.equals(currentHolder)) {
                redisTemplate.delete(lockKey);
                log.info("[{}] Released lock {}", instanceId, lockKey);
            }
        }
    }

    public List<Loan> listLoans() {
        return Collections.unmodifiableList(loans);
    }
}
