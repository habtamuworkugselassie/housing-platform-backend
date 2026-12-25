package com.housingplatform.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.notification.domain.Notification;
import com.housingplatform.notification.repository.NotificationRepository;
import com.housingplatform.notification.service.impl.AdminAlertListenerImpl;
import com.housingplatform.shared.dto.AdminAlert;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class AdminAlertListenerTest {

    private final UserRepository users = mock(UserRepository.class);
    private final NotificationRepository notifications = mock(NotificationRepository.class);
    private final AdminAlertListenerImpl listener =
            new AdminAlertListenerImpl(users, notifications);

    @Test
    @SuppressWarnings("unchecked")
    void theAdminWhoDidItIsNotToldOfTheirOwnAction() {
        UUID actor = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        when(users.findIdsByRolesAndStatus(anyCollection(), any()))
                .thenReturn(List.of(actor, other));

        listener.onAdminAlert(
                new AdminAlert(
                        "New enquiry",
                        "Abel asked.",
                        "/admin/enquiries",
                        "ListingEnquiry",
                        null,
                        actor));

        ArgumentCaptor<List<Notification>> saved = ArgumentCaptor.forClass(List.class);
        verify(notifications).saveAll(saved.capture());
        assertThat(saved.getValue()).extracting(Notification::getUserId).containsExactly(other);
        assertThat(saved.getValue().get(0).getActorUserId()).isEqualTo(actor);
    }

    @Test
    @SuppressWarnings("unchecked")
    void anAdminAlreadyToldAboutARecordIsNotToldAgain() {
        UUID told = UUID.randomUUID();
        UUID fresh = UUID.randomUUID();
        UUID target = UUID.randomUUID();
        when(users.findIdsByRolesAndStatus(anyCollection(), any()))
                .thenReturn(List.of(told, fresh));
        when(notifications.findUserIdsTold(any(), any(), any())).thenReturn(List.of(told));

        listener.onAdminAlert(
                new AdminAlert("Reported", "m", "/admin/reports", "ContentReport", target, null));

        ArgumentCaptor<List<Notification>> saved = ArgumentCaptor.forClass(List.class);
        verify(notifications).saveAll(saved.capture());
        assertThat(saved.getValue()).extracting(Notification::getUserId).containsExactly(fresh);
        assertThat(saved.getValue().get(0).getTargetId()).isEqualTo(target);
    }

    @Test
    void aFailureToNotifyIsNeverThrownBackAtWhatThePersonDid() {
        when(users.findIdsByRolesAndStatus(anyCollection(), any()))
                .thenThrow(new IllegalStateException("database away"));
        assertThatCode(
                        () ->
                                listener.onAdminAlert(
                                        new AdminAlert("t", "m", "/admin", null, null, null)))
                .doesNotThrowAnyException();
    }
}
