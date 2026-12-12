package com.housingplatform.purchase.dto;

import jakarta.validation.constraints.Size;

/** Where to send a refund: a bank and account number, or a wallet number. */
public record RefundAccountRequest(@Size(max = 500, message = "Too long") String account) {}
