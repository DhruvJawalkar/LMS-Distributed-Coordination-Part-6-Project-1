package com.lms.loan.client;

import com.lms.loan.model.BookAvailability;
import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;

@FeignClient(name = "catalog-service", url = "${catalog.service.url}")
public interface CatalogClient {

    @GetMapping("/catalog/{isbn}/availability")
    BookAvailability getAvailability(@PathVariable("isbn") String isbn);

    @PostMapping("/catalog/{isbn}/decrement")
    void decrementAvailability(@PathVariable("isbn") String isbn);
}
