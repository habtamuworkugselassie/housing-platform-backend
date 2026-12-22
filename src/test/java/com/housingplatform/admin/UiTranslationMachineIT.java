package com.housingplatform.admin;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.admin.service.MachineTranslator;
import com.housingplatform.admin.service.UiTranslationService;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** A sentence of the site's own text that no one translated is translated by the machine. */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@TestPropertySource(properties = "app.content-translation.background=false")
class UiTranslationMachineIT extends BaseIntegrationTest {

    @Autowired UiTranslationService translations;
    @MockBean MachineTranslator machine;

    @Test
    void theMachineFillsWhatNoOneTypedAndNeverReplacesAnAdmin() {
        String free = "Book a stand today " + System.nanoTime();
        String typed = "Call us " + System.nanoTime();
        String slot = "You have {1} messages " + System.nanoTime();
        String broken = "Pay {1} birr " + System.nanoTime();
        translations.save("am", typed, "ይደውሉልን");
        when(machine.isConfigured()).thenReturn(true);
        when(machine.translate(eq("am"), any(), anyList(), anyInt()))
                .thenAnswer(
                        call -> {
                            List<String> texts = call.getArgument(2);
                            return texts.stream()
                                    .map(
                                            t ->
                                                    t.equals(free)
                                                            ? "ዛሬ ዳስ ይያዙ"
                                                            : t.equals(slot)
                                                                    ? "{1} መልዕክቶች አሉዎት"
                                                                    : "ብር ይክፈሉ")
                                    .toList();
                        });

        var answer = translations.translateByMachine("am", List.of(free, typed, slot, broken));
        assertThat(answer.machineConfigured()).isTrue();

        var am = translations.dictionary("am");
        assertThat(am).containsEntry(free, "ዛሬ ዳስ ይያዙ").containsEntry(slot, "{1} መልዕክቶች አሉዎት");
        // What an admin typed stands, and a translation that lost its {1} is not shown.
        assertThat(am).containsEntry(typed, "ይደውሉልን").doesNotContainKey(broken);
        assertThat(translations.list("am"))
                .filteredOn(e -> e.source().equals(free))
                .singleElement()
                .satisfies(e -> assertThat(e.origin()).isEqualTo("MACHINE"));

        // Correcting the machine's wording makes it the admin's.
        translations.save("am", free, "ዛሬውኑ ዳስ ይያዙ");
        assertThat(translations.list("am"))
                .filteredOn(e -> e.source().equals(free))
                .singleElement()
                .satisfies(e -> assertThat(e.origin()).isEqualTo("ADMIN"));
        // A sentence the machine could not do is not sent again the same day.
        assertThat(translations.translateByMachine("am", List.of(broken)).queued()).isZero();
        for (String s : List.of(free, typed, slot)) translations.save("am", s, "");
    }
}
