package com.housingplatform.construction.service.impl;

import static com.housingplatform.construction.ConstructionTestAuth.signIn;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.housingplatform.construction.ConstructionTestAuth;
import com.housingplatform.construction.domain.ConstructionProject;
import com.housingplatform.construction.dto.ConstructionAssignmentEvent;
import com.housingplatform.construction.repository.ConstructionPhaseRepository;
import com.housingplatform.construction.repository.ProjectTeamMemberRepository;
import com.housingplatform.identity.repository.UserRepository;
import com.housingplatform.notification.domain.Notification;
import com.housingplatform.notification.repository.NotificationRepository;
import com.housingplatform.notification.service.impl.ConstructionAssignmentListenerImpl;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

/** Who is told when a task or an issue is given to someone, and what they read. */
class ConstructionAssignmentNoticeTest {

    private final ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    private final ProjectWorkSupport support =
            new ProjectWorkSupport(
                    mock(ConstructionPhaseRepository.class),
                    mock(ProjectTeamMemberRepository.class),
                    mock(UserRepository.class),
                    events);
    private final ConstructionProject project =
            ConstructionProject.builder().id(UUID.randomUUID()).name("Bole tower").build();
    private final UUID me = UUID.randomUUID();
    private final UUID abebe = UUID.randomUUID();

    @AfterEach
    void tearDown() {
        ConstructionTestAuth.clear();
    }

    @Test
    void theNewAssigneeIsToldNotWhoGaveItNorSomeoneAlreadyOnIt() {
        signIn(me, UUID.randomUUID(), "realtor");
        support.notifyAssigned(project, me, null, "ProjectTask", UUID.randomUUID(), "Pour");
        support.notifyAssigned(project, abebe, abebe, "ProjectTask", UUID.randomUUID(), "Pour");
        support.notifyAssigned(project, null, abebe, "ProjectTask", UUID.randomUUID(), "Pour");
        verify(events, never()).publishEvent(any(Object.class));

        support.notifyAssigned(project, abebe, null, "ProjectTask", UUID.randomUUID(), "Pour");
        ArgumentCaptor<Object> sent = ArgumentCaptor.forClass(Object.class);
        verify(events).publishEvent(sent.capture());
        ConstructionAssignmentEvent e = (ConstructionAssignmentEvent) sent.getValue();
        assertThat(e.userId()).isEqualTo(abebe);
        assertThat(e.actorUserId()).isEqualTo(me);
        assertThat(e.projectName()).isEqualTo("Bole tower");
    }

    @Test
    void theNotificationLinksToTheProject() {
        NotificationRepository repo = mock(NotificationRepository.class);
        UUID issueId = UUID.randomUUID();
        new ConstructionAssignmentListenerImpl(repo)
                .onAssigned(
                        new ConstructionAssignmentEvent(
                                abebe,
                                me,
                                project.getId(),
                                "Bole tower",
                                "ProjectIssue",
                                issueId,
                                "Late cement"));
        ArgumentCaptor<Notification> saved = ArgumentCaptor.forClass(Notification.class);
        verify(repo).save(saved.capture());
        Notification n = saved.getValue();
        assertThat(n.getUserId()).isEqualTo(abebe);
        assertThat(n.getType()).isEqualTo(Notification.NotificationType.CONSTRUCTION_ASSIGNED);
        assertThat(n.getTitle()).isEqualTo("An issue was given to you: Late cement");
        assertThat(n.getActionUrl())
                .isEqualTo("/workspace/construction/projects/" + project.getId());
        assertThat(n.getTargetId()).isEqualTo(issueId);
    }
}
