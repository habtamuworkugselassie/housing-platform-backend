package com.housingplatform.enquiry.service;

import com.housingplatform.enquiry.domain.ListingEnquiry;
import com.housingplatform.enquiry.dto.ListingEnquiryRequest;
import com.housingplatform.enquiry.dto.ListingEnquiryResponse;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface ListingEnquiryService {

    ListingEnquiryResponse submit(ListingEnquiryRequest request);

    Page<ListingEnquiryResponse> adminList(ListingEnquiry.Status status, Pageable pageable);

    long countNew();

    ListingEnquiryResponse updateStatus(UUID id, ListingEnquiry.Status status);

    /** The enquiries sent to the signed-in user's company, newest first. */
    Page<ListingEnquiryResponse> received(ListingEnquiry.Status status, Pageable pageable);

    /** How many enquiries to the signed-in user's company nobody has answered yet. */
    long countReceivedNew();

    /** The company marks an enquiry it received as contacted or closed. */
    ListingEnquiryResponse updateReceivedStatus(UUID id, ListingEnquiry.Status status);

    /** The enquiries the signed-in user sent while signed in, newest first. */
    Page<ListingEnquiryResponse> mine(Pageable pageable);
}
