package com.lms.catalog.service;

import com.lms.catalog.model.BookAvailability;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

@Service
public class CatalogService {

    private final Map<String, AtomicInteger> inventory = new ConcurrentHashMap<>();

    public CatalogService() {
        inventory.put("978-0-13-468599-1", new AtomicInteger(1));
        inventory.put("978-0-13-235088-4", new AtomicInteger(1));
        inventory.put("978-0-20-163361-0", new AtomicInteger(1));
    }

    public BookAvailability getAvailability(String isbn) {
        AtomicInteger copies = inventory.getOrDefault(isbn, new AtomicInteger(0));
        return new BookAvailability(isbn, copies.get());
    }

    public int decrement(String isbn) {
        AtomicInteger copies = inventory.computeIfAbsent(isbn, k -> new AtomicInteger(0));
        return copies.decrementAndGet();
    }

    public int reset(String isbn) {
        inventory.put(isbn, new AtomicInteger(1));
        return 1;
    }
}
