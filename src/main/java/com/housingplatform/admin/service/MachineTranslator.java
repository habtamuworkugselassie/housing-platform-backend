package com.housingplatform.admin.service;

import java.util.List;

/** Turns English text into another language by machine. */
public interface MachineTranslator {

    /** False when no translation service is set up on this server: nothing is translated. */
    boolean isConfigured();

    /**
     * The texts in the language named (code {@code am}, name {@code Amharic}), in the same order.
     * An entry is null where the machine gave nothing usable; the whole call throws when the
     * service could not be reached or did not answer within {@code timeoutMs}.
     */
    List<String> translate(String code, String languageName, List<String> texts, int timeoutMs);
}
