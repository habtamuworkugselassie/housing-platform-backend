package com.housingplatform.shared.api;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class PublicVersionControllerTest {

    @Test
    void reportsWhatTheImageWasBuiltWith() {
        var v = new PublicVersionController("1.4.2", "abc123", "2026-12-13T10:00:00Z").version();
        assertThat(v).containsEntry("version", "1.4.2").containsEntry("commit", "abc123");
        assertThat(v).containsEntry("builtAt", "2026-12-13T10:00:00Z");
    }

    @Test
    void aBuildOutsideTheDeployWorkflowSaysDev() {
        var v = new PublicVersionController("", "unknown", "").version();
        assertThat(v).containsEntry("version", "dev").containsEntry("commit", "");
    }
}
