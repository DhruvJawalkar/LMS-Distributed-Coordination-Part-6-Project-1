package com.lms.loan.controller;

import com.lms.loan.exception.BookLockedException;
import com.lms.loan.exception.BookNotAvailableException;
import com.lms.loan.model.CheckoutRequest;
import com.lms.loan.model.Loan;
import com.lms.loan.service.LoanService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

@RestController
@RequiredArgsConstructor
public class LoanController {

    private final LoanService loanService;

    @Value("${loan.instance-id}")
    private String instanceId;

    @PostMapping("/loans/checkout")
    public Loan checkout(@RequestBody CheckoutRequest request) {
        return loanService.checkoutWithLock(request);
    }

    @PostMapping("/loans/checkout-unsafe")
    public Loan checkoutUnsafe(@RequestBody CheckoutRequest request) throws InterruptedException {
        return loanService.checkoutWithoutLock(request);
    }

    @GetMapping("/loans")
    public List<Loan> listLoans() {
        return loanService.listLoans();
    }

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "UP", "instance", instanceId);
    }

    @ExceptionHandler(BookLockedException.class)
    public ResponseEntity<Map<String, String>> handleLocked(BookLockedException ex) {
        return ResponseEntity.status(HttpStatus.CONFLICT).body(Map.of("error", ex.getMessage()));
    }

    @ExceptionHandler(BookNotAvailableException.class)
    public ResponseEntity<Map<String, String>> handleNotAvailable(BookNotAvailableException ex) {
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(Map.of("error", ex.getMessage()));
    }
}
