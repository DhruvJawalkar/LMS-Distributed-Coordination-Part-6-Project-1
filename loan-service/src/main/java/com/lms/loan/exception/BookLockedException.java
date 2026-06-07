package com.lms.loan.exception;

public class BookLockedException extends RuntimeException {
    public BookLockedException(String message) {
        super(message);
    }
}
