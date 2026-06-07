package com.lms.catalog.controller;

import com.lms.catalog.model.BookAvailability;
import com.lms.catalog.service.CatalogService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequiredArgsConstructor
public class CatalogController {

    private final CatalogService catalogService;

    @GetMapping("/catalog/{isbn}/availability")
    public BookAvailability getAvailability(@PathVariable String isbn) {
        return catalogService.getAvailability(isbn);
    }

    @PostMapping("/catalog/{isbn}/decrement")
    public BookAvailability decrement(@PathVariable String isbn) {
        int copies = catalogService.decrement(isbn);
        return new BookAvailability(isbn, copies);
    }

    @PostMapping("/catalog/{isbn}/reset")
    public BookAvailability reset(@PathVariable String isbn) {
        int copies = catalogService.reset(isbn);
        return new BookAvailability(isbn, copies);
    }

    @GetMapping("/health")
    public Map<String, String> health() {
        return Map.of("status", "UP");
    }
}
