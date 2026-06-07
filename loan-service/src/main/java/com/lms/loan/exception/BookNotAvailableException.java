package com.lms.loan.exception;

public class BookNotAvailableException extends RuntimeException {
    public BookNotAvailableException(String isbn) {
        super("Book " + isbn + " is not available");
    }
}
