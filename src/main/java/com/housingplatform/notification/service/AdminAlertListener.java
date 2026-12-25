package com.housingplatform.notification.service;

import com.housingplatform.shared.dto.AdminAlert;

/** Tells every admin about an {@link AdminAlert}: one notification each, in the portal's bell. */
public interface AdminAlertListener {
    void onAdminAlert(AdminAlert alert);
}
