package com.lms.loan.model;

import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
public class CheckoutRequest {
    private String memberId;
    private String isbn;
}
