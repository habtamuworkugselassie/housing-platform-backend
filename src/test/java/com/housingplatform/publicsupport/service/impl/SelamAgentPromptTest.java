package com.housingplatform.publicsupport.service.impl;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** The agent is one persona; where the reader is and their language only add to it. */
class SelamAgentPromptTest {

    @Test
    void theAgentIsSelamAndKeepsItsRules() {
        String prompt = PublicSupportChatServiceImpl.systemPrompt(null, null);
        assertThat(prompt).contains("You are Selam");
        // The rules that keep answers true.
        assertThat(prompt).contains("Never invent a listing, a price, a date, a contact");
        assertThat(prompt).contains("areas inside Addis Ababa");
        assertThat(prompt).contains("You do not see any account");
        assertThat(prompt).contains("You are an AI");
    }

    @Test
    void neverWritesTheExposDatesItself() {
        // The dates come from the EXPO snippet (ExpoDatesService), never from the prompt.
        String prompt = PublicSupportChatServiceImpl.systemPrompt(null, null);
        assertThat(prompt).doesNotContainPattern("20\\d\\d");
        assertThat(prompt)
                .doesNotContainPattern(
                        "(?i)january|february|march|april|june|july|august|september|october|november|december");
    }

    @Test
    void directionsFollowWhereTheReaderIs() {
        String web = PublicSupportChatServiceImpl.systemPrompt("en", null);
        String app = PublicSupportChatServiceImpl.systemPrompt("en", "app");
        assertThat(web).contains("the reader is on the website").contains("top bar");
        assertThat(app).contains("the reader is in the mobile app").contains("bottom bar");
        assertThat(app).doesNotContain("the reader is on the website");
        // Anything that is not the app is the website.
        assertThat(PublicSupportChatServiceImpl.systemPrompt("en", "kiosk")).isEqualTo(web);
    }

    @Test
    void theLanguageComesFromTheReadersScreen() {
        assertThat(PublicSupportChatServiceImpl.systemPrompt("am", null))
                .contains("Answer in Amharic");
        assertThat(PublicSupportChatServiceImpl.systemPrompt(" EN ", null))
                .contains("Answer in English");
        // No language sent (an older client): follow the question, as before.
        assertThat(PublicSupportChatServiceImpl.systemPrompt(null, null))
                .contains("answer in the language the reader writes in");
        assertThat(PublicSupportChatServiceImpl.systemPrompt("fr", null))
                .contains("answer in the language the reader writes in");
    }

    @Test
    void severalModelsMayBeNamedAndAreAskedInOrder() {
        assertThat(PublicSupportChatServiceImpl.models("openai/gpt-oss-120b, qwen/qwen3.8-27b ,"))
                .containsExactly("openai/gpt-oss-120b", "qwen/qwen3.8-27b");
        assertThat(PublicSupportChatServiceImpl.models("gpt-4o-mini"))
                .containsExactly("gpt-4o-mini");
        assertThat(PublicSupportChatServiceImpl.models(" ")).isEmpty();
    }
}
