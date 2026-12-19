package com.housingplatform.admin.service.impl;

import com.housingplatform.admin.domain.UiTranslation;
import com.housingplatform.admin.dto.UiTranslationDtos.Entry;
import com.housingplatform.admin.repository.UiTranslationRepository;
import com.housingplatform.admin.service.ContentTranslationConfig;
import com.housingplatform.admin.service.UiTranslationService;
import com.housingplatform.shared.exception.BusinessException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class UiTranslationServiceImpl implements UiTranslationService {

    static final int MAX_SOURCE = 2000;
    static final int MAX_TRANSLATION = 4000;

    private final UiTranslationRepository repository;

    /** The languages the site is offered in besides English: a setting, not a list in code. */
    private final ContentTranslationConfig config;

    @Override
    @Transactional(readOnly = true)
    public Map<String, String> dictionary(String locale) {
        Map<String, String> out = new LinkedHashMap<>();
        if (locale == null || !config.languages().containsKey(locale)) return out;
        for (UiTranslation t : repository.findByLocaleOrderByUpdatedAtDesc(locale)) {
            out.putIfAbsent(t.getSourceText(), t.getTranslatedText());
        }
        return out;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Entry> list(String locale) {
        return repository.findByLocaleOrderByUpdatedAtDesc(checked(locale)).stream()
                .map(UiTranslationServiceImpl::entry)
                .toList();
    }

    @Override
    @Transactional
    public Entry save(String locale, String source, String translation) {
        String l = checked(locale);
        String s = source == null ? "" : source.trim();
        if (s.isEmpty()) throw new BusinessException("The sentence to translate is missing.");
        if (s.length() > MAX_SOURCE)
            throw new BusinessException("The sentence is too long to translate as one piece.");
        String t = translation == null ? "" : translation.trim();
        if (t.length() > MAX_TRANSLATION)
            throw new BusinessException(
                    "The translation is too long (at most " + MAX_TRANSLATION + " characters).");
        String hash = hash(s);
        var existing = repository.findByLocaleAndSourceHash(l, hash);
        if (t.isEmpty()) {
            existing.ifPresent(repository::delete);
            return null;
        }
        UiTranslation row =
                existing.orElseGet(
                        () -> UiTranslation.builder().locale(l).sourceHash(hash).build());
        row.setSourceText(s);
        row.setTranslatedText(t);
        return entry(repository.saveAndFlush(row));
    }

    private String checked(String locale) {
        if (locale == null || !config.languages().containsKey(locale.trim()))
            throw new BusinessException("Unknown language: " + locale);
        return locale.trim();
    }

    private static Entry entry(UiTranslation t) {
        return new Entry(t.getLocale(), t.getSourceText(), t.getTranslatedText(), t.getUpdatedAt());
    }

    static String hash(String text) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(text.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
