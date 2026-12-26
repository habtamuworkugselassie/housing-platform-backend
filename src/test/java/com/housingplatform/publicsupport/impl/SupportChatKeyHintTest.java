package com.housingplatform.publicsupport.impl;

import static org.assertj.core.api.Assertions.assertThat;

import com.housingplatform.publicsupport.service.impl.PublicSupportChatServiceImpl;
import org.junit.jupiter.api.Test;

class SupportChatKeyHintTest {

    @Test
    void theLogShowsWhichKeyIsLoadedButNeverTheKey() {
        // Made up, and not in the shape of any provider's key.
        String key = "testkey-" + "0123456789".repeat(3) + "-WXYZ";
        String hint = PublicSupportChatServiceImpl.keyHint(key);

        assertThat(hint).isEqualTo("test...WXYZ (43 characters)");
        assertThat(hint).doesNotContain(key.substring(4, key.length() - 4));
    }

    @Test
    void aMissingOrBrokenKeyIsNamedAsSuch() {
        assertThat(PublicSupportChatServiceImpl.keyHint(null)).isEqualTo("none");
        assertThat(PublicSupportChatServiceImpl.keyHint("  ")).isEqualTo("none");
        assertThat(PublicSupportChatServiceImpl.keyHint("short"))
                .isEqualTo("set (5 characters, too short to be a key)");
    }
}
