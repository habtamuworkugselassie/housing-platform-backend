package com.housingplatform.admin.service;

import com.housingplatform.admin.dto.ContentTranslationDtos.FieldEntry;
import com.housingplatform.admin.dto.ContentTranslationDtos.SettingsEntry;
import java.util.List;
import java.util.Map;

/**
 * What is translated and how, as an admin set it: the languages, the text fields of the entities
 * (read from the entities: {@code Property.title}, {@code Building.description}), and when the
 * machine is asked.
 */
public interface ContentTranslationConfig {

    /** Language code to its name, in the order set (am to Amharic). */
    Map<String, String> languages();

    boolean translateOnSave();

    boolean translateOnRead();

    /**
     * Whether this text field of an entity is translated ({@code Property}, {@code title}). The
     * fields are read from the entities themselves; an admin switches each on or off.
     */
    boolean fieldEnabled(String entity, String attribute);

    /** The entity fields switched on, as {@code Entity.attribute}. */
    java.util.Set<String> enabledFields();

    SettingsEntry settings();

    SettingsEntry saveSettings(SettingsEntry settings);

    List<FieldEntry> fields();

    FieldEntry setField(String name, boolean enabled);
}
