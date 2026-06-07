package com.lms.loan.model;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@AllArgsConstructor
@NoArgsConstructor
public class Loan {
    private String loanId;
    private String memberId;
    private String isbn;
    private String issuedBy;
}
