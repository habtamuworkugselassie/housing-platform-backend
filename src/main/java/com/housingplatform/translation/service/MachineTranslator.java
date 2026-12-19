package com.housingplatform.translation.service;

import java.util.List;

/** Turns English text into another language by machine. */
public interface MachineTranslator {

    /** False when no translation service is set up on this server: nothing is translated. */
    boolean isConfigured();

    /**
     * The texts in {@code locale}, in the same order. An entry is null where the machine gave
     * nothing usable; the whole call throws when the service could not be reached.
     */
    List<String> translate(String locale, List<String> texts);
}
