package com.housingplatform.publicsupport;

import static org.assertj.core.api.Assertions.assertThat;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.publicsupport.dto.ChatMessageDto;
import com.housingplatform.publicsupport.dto.PublicSupportChatRequest;
import com.housingplatform.publicsupport.dto.PublicSupportChatResponse;
import com.housingplatform.publicsupport.service.PublicSupportChatService;
import com.housingplatform.publicsupport.service.SupportChatPublicKnowledge;
import com.housingplatform.publicsupport.service.SupportChatRagContextService;
import com.housingplatform.shared.seo.PublicPaths;
import com.housingplatform.shared.service.ExpoDatesService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/** What the agent is told beyond properties and companies, all of it from public sources. */
class SelamAgentKnowledgeIT extends BaseIntegrationTest {

    @Autowired SupportChatPublicKnowledge knowledge;
    @Autowired SupportChatRagContextService context;
    @Autowired PublicSupportChatService chat;
    @Autowired ExpoDatesService expoDates;

    @Test
    void theExposDatesAreTheOnesAnAdminSet() {
        String facts = knowledge.standingFacts();
        assertThat(facts).contains("EXPO");
        assertThat(facts).contains(expoDates.current().dates());
        assertThat(facts).contains(expoDates.current().ethiopianDatesAm());
    }

    @Test
    void verificationLevelsAndAddressesComeFromTheCodeThatOwnsThem() {
        String facts = knowledge.standingFacts();
        assertThat(facts).contains("VERIFICATION").contains("NONE, HALF, FULL");
        assertThat(facts).contains("SITE_ADDRESSES").contains(PublicPaths.PROPERTIES);
        PublicPaths.DIRECTORY
                .keySet()
                .forEach(key -> assertThat(facts).contains("/directory/" + key));
    }

    @Test
    void theStandingFactsLeadTheBlockSoTheyAreNeverCutOff() {
        String block = context.buildContextBlock("Where is the Expo and when?");
        assertThat(block).startsWith("FACTUAL_SNIPPETS_FROM_DATABASE");
        assertThat(block.indexOf("EXPO")).isBetween(0, 700);
    }

    @Test
    void aQuestionThatMatchesNothingStillAnswersWithoutInventing() {
        // No building, product or tender is called this: the sections are simply absent.
        assertThat(knowledge.matching("zzqqxxyy wwvvuutt")).isEmpty();
        assertThat(knowledge.matching("")).isEmpty();
    }

    @Test
    void theAddressTakesTheOldRequestAndTheNewOptionalFields() {
        PublicSupportChatRequest old = new PublicSupportChatRequest();
        old.setMessages(List.of(message("Hello")));
        PublicSupportChatResponse first = chat.reply(old);
        assertThat(first.getReply()).isNotBlank();

        PublicSupportChatRequest fromApp = new PublicSupportChatRequest();
        fromApp.setMessages(List.of(message("ሰላም")));
        fromApp.setLocale("am");
        fromApp.setChannel("app");
        // No model answers in a test: a reader in Amharic is still answered in Amharic.
        assertThat(chat.reply(fromApp).getReply()).contains("ይቅርታ").doesNotContain("Marketplace");
    }

    private static ChatMessageDto message(String text) {
        ChatMessageDto m = new ChatMessageDto();
        m.setRole("user");
        m.setContent(text);
        return m;
    }
}
