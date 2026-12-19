package com.housingplatform.admin.service;

import com.housingplatform.admin.dto.ContentTranslationDtos.FieldEntry;
import com.housingplatform.admin.dto.ContentTranslationDtos.SettingsEntry;
import java.util.List;
import java.util.Map;

/**
 * What is translated and how, as an admin set it: the languages, the kinds of text (fields), and
 * when the machine is asked. Nothing of this is fixed in code.
 */
public interface ContentTranslationConfig {

    /** Language code to its name, in the order set (am to Amharic). */
    Map<String, String> languages();

    boolean translateOnSave();

    boolean translateOnRead();

    /**
     * Whether text in this field of a response is translated. A field seen for the first time is
     * recorded with a guess from its name (a name, a code or an address of a page is left alone).
     */
    boolean fieldEnabled(String name, String sample);

    SettingsEntry settings();

    SettingsEntry saveSettings(SettingsEntry settings);

    List<FieldEntry> fields();

    FieldEntry setField(String name, boolean enabled);
}
