package com.housingplatform.purchase.dto;

import com.housingplatform.shared.domain.TransferRecipient;

/**
 * @param paidTo set by an admin to correct whose account the transfer actually arrived in; left
 *     out, what the buyer said stands
 */
public record BalanceReviewRequest(boolean approve, String note, TransferRecipient paidTo) {}
