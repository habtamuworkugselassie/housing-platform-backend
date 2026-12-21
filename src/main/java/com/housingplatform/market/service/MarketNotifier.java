package com.housingplatform.market.service;

import com.housingplatform.identity.domain.Organization;
import com.housingplatform.market.domain.ProductOrder;
import com.housingplatform.market.domain.QuoteRequest;
import com.housingplatform.market.domain.Tender;
import com.housingplatform.market.domain.TenderBid;

/**
 * In-app notifications and branded mails for quotes and product orders. Notifications are saved in
 * the caller's transaction; mails are built here and sent on a background thread, so a mail failure
 * never fails the order.
 */
public interface MarketNotifier {

    void quoteRequested(QuoteRequest r);

    void quoteSent(QuoteRequest r);

    void quoteDeclined(QuoteRequest r);

    void quoteAccepted(QuoteRequest r, ProductOrder order);

    void orderPlaced(ProductOrder o);

    void orderStatusChanged(ProductOrder o, String note);

    void buyerUpdatedOrder(ProductOrder o, String what);

    void tenderInvitation(Tender t, Organization org);

    void tenderReminder(Tender t, Organization org);

    /** A company invited to a tender is told it takes bids again, and until when. */
    void tenderReopened(Tender t, Organization org);

    /**
     * Tells the company that posted the tender that a bid came in, in the app and by email, as a
     * seller hears about a new order or quote request. Bids are sealed until the opening date, so
     * the message names the bidder and never the amount.
     */
    void bidReceived(Tender t, Organization bidder);

    void tenderOpened(Tender t, long bids);

    void questionAnswered(Tender t, Organization org);

    void bidOutcome(Tender t, Organization bidder, TenderBid.Status status, String message);
}
