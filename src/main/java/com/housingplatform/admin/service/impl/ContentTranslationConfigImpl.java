package com.housingplatform.admin.service.impl;

import com.housingplatform.admin.domain.ContentTranslationField;
import com.housingplatform.admin.domain.ContentTranslationSettings;
import com.housingplatform.admin.dto.ContentTranslationDtos.FieldEntry;
import com.housingplatform.admin.dto.ContentTranslationDtos.Language;
import com.housingplatform.admin.dto.ContentTranslationDtos.SettingsEntry;
import com.housingplatform.admin.repository.ContentTranslationFieldRepository;
import com.housingplatform.admin.repository.ContentTranslationSettingsRepository;
import com.housingplatform.admin.service.ContentTranslationConfig;
import com.housingplatform.shared.exception.BusinessException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * See {@link ContentTranslationConfig}. Kept in memory; the database is read once and on a change.
 */
@Service
@Slf4j
public class ContentTranslationConfigImpl implements ContentTranslationConfig {

    private static final Pattern CODE = Pattern.compile("^[a-z]{2,3}(-[A-Za-z]{2,4})?$");

    /**
     * The first guess for a field nobody has decided on: a name (of a person, a company, a
     * building, a file), a code or an address of a page is not prose to translate. A category's or
     * label's English name ({@code nameEn}) is.
     */
    private static final Pattern NOT_PROSE_FIELD =
            Pattern.compile(
                    "(?i)^(.*name|brand|slug|reference|.*ref|email|.*email|phone.*|.*phone|website"
                            + "|.*url|.*uri|.*path|.*link|code|.*code|key|.*key|id|.*id|token.*"
                            + "|status|.*status|type|.*type|kind|role.*|currency|locale|language"
                            + "|sku|model|username|password|.*number|.*hash|.*mime.*|contenttype"
                            + "|options|tags|createdby|updatedby|signature.*|.*by)$");

    private final ContentTranslationSettingsRepository settingsRepository;
    private final ContentTranslationFieldRepository fieldRepository;
    private final TransactionTemplate newTx;

    private volatile ContentTranslationSettings cached;
    private volatile Map<String, String> languages;
    private final Map<String, Boolean> fields = new ConcurrentHashMap<>();
    private volatile boolean fieldsLoaded;

    public ContentTranslationConfigImpl(
            ContentTranslationSettingsRepository settingsRepository,
            ContentTranslationFieldRepository fieldRepository,
            PlatformTransactionManager txManager) {
        this.settingsRepository = settingsRepository;
        this.fieldRepository = fieldRepository;
        this.newTx = new TransactionTemplate(txManager);
        this.newTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    private ContentTranslationSettings row() {
        ContentTranslationSettings s = cached;
        if (s != null) return s;
        synchronized (this) {
            if (cached == null) {
                cached =
                        newTx.execute(
                                tx ->
                                        settingsRepository.findAll().stream()
                                                .min(
                                                        Comparator.comparing(
                                                                ContentTranslationSettings
                                                                        ::getCreatedAt))
                                                .orElseGet(
                                                        () ->
                                                                settingsRepository.saveAndFlush(
                                                                        ContentTranslationSettings
                                                                                .builder()
                                                                                .build())));
                languages = parse(cached.getLanguages());
            }
            return cached;
        }
    }

    static Map<String, String> parse(String text) {
        Map<String, String> out = new LinkedHashMap<>();
        if (text == null) return out;
        for (String line : text.split("\\R")) {
            int at = line.indexOf('=');
            if (at <= 0) continue;
            String code = line.substring(0, at).trim();
            String name = line.substring(at + 1).trim();
            if (CODE.matcher(code).matches() && !name.isEmpty() && !"en".equals(code))
                out.putIfAbsent(code, name);
        }
        return out;
    }

    @Override
    public Map<String, String> languages() {
        row();
        return languages;
    }

    @Override
    public boolean translateOnSave() {
        return row().isTranslateOnSave();
    }

    @Override
    public boolean translateOnRead() {
        return row().isTranslateOnRead();
    }

    static boolean guess(String name) {
        if (name.endsWith("NameEn") || name.equals("nameEn") || name.equals("labelEn")) return true;
        return !NOT_PROSE_FIELD.matcher(name).matches();
    }

    private void loadFields() {
        if (fieldsLoaded) return;
        synchronized (fields) {
            if (fieldsLoaded) return;
            newTx.executeWithoutResult(
                    tx ->
                            fieldRepository
                                    .findAll()
                                    .forEach(f -> fields.put(f.getName(), f.isEnabled())));
            fieldsLoaded = true;
        }
    }

    @Override
    public boolean fieldEnabled(String name, String sample) {
        if (name == null || name.isBlank() || name.length() > 120) return false;
        loadFields();
        Boolean known = fields.get(name);
        if (known != null) return known;
        boolean enabled = guess(name);
        if (fields.putIfAbsent(name, enabled) == null) {
            String shown =
                    sample == null
                            ? null
                            : sample.length() > 300 ? sample.substring(0, 300) : sample;
            try {
                newTx.executeWithoutResult(
                        tx ->
                                fieldRepository.saveAndFlush(
                                        ContentTranslationField.builder()
                                                .name(name)
                                                .enabled(enabled)
                                                .sampleText(shown)
                                                .build()));
            } catch (RuntimeException e) {
                log.debug("Content field already recorded: {}", name);
            }
        }
        return fields.get(name);
    }

    @Override
    public SettingsEntry settings() {
        ContentTranslationSettings s = row();
        List<Language> list = new ArrayList<>();
        languages.forEach((code, name) -> list.add(new Language(code, name)));
        return new SettingsEntry(list, s.isTranslateOnSave(), s.isTranslateOnRead());
    }

    @Override
    public synchronized SettingsEntry saveSettings(SettingsEntry wanted) {
        if (wanted == null || wanted.languages() == null || wanted.languages().isEmpty())
            throw new BusinessException("Keep at least one language.");
        StringBuilder text = new StringBuilder();
        Map<String, String> seen = new LinkedHashMap<>();
        for (Language l : wanted.languages()) {
            String code = l.code() == null ? "" : l.code().trim().toLowerCase(Locale.ROOT);
            String name = l.name() == null ? "" : l.name().trim();
            if (!CODE.matcher(code).matches() || "en".equals(code))
                throw new BusinessException(
                        "A language needs its code, for example am, om or ti: " + l.code());
            if (name.isEmpty() || name.length() > 60 || name.contains("=") || name.contains("\n"))
                throw new BusinessException("Give the language " + code + " a name.");
            if (seen.put(code, name) != null)
                throw new BusinessException("The language " + code + " is listed twice.");
            text.append(code).append('=').append(name).append('\n');
        }
        ContentTranslationSettings current = row();
        ContentTranslationSettings saved =
                newTx.execute(
                        tx -> {
                            ContentTranslationSettings s =
                                    settingsRepository.findById(current.getId()).orElse(current);
                            s.setLanguages(text.toString().trim());
                            s.setTranslateOnSave(wanted.translateOnSave());
                            s.setTranslateOnRead(wanted.translateOnRead());
                            return settingsRepository.saveAndFlush(s);
                        });
        cached = saved;
        languages = parse(saved.getLanguages());
        return settings();
    }

    @Override
    public List<FieldEntry> fields() {
        loadFields();
        return newTx.execute(
                tx ->
                        fieldRepository.findAll().stream()
                                .sorted(Comparator.comparing(ContentTranslationField::getName))
                                .map(
                                        f ->
                                                new FieldEntry(
                                                        f.getName(),
                                                        f.isEnabled(),
                                                        f.getSampleText()))
                                .toList());
    }

    @Override
    public FieldEntry setField(String name, boolean enabled) {
        loadFields();
        ContentTranslationField saved =
                newTx.execute(
                        tx -> {
                            ContentTranslationField f =
                                    fieldRepository
                                            .findByName(name)
                                            .orElseThrow(
                                                    () ->
                                                            new BusinessException(
                                                                    "This field is not listed."));
                            f.setEnabled(enabled);
                            return fieldRepository.saveAndFlush(f);
                        });
        fields.put(saved.getName(), saved.isEnabled());
        return new FieldEntry(saved.getName(), saved.isEnabled(), saved.getSampleText());
    }
}
