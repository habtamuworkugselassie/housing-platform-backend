package com.housingplatform.admin.service.impl;

import com.housingplatform.admin.domain.UiTranslation;
import com.housingplatform.admin.dto.UiTranslationDtos.Entry;
import com.housingplatform.admin.dto.UiTranslationDtos.MachineAnswer;
import com.housingplatform.admin.repository.UiTranslationRepository;
import com.housingplatform.admin.service.ContentTranslationConfig;
import com.housingplatform.admin.service.MachineTranslator;
import com.housingplatform.admin.service.UiTranslationService;
import com.housingplatform.shared.exception.BusinessException;
import jakarta.annotation.PreDestroy;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@Slf4j
public class UiTranslationServiceImpl implements UiTranslationService {

    static final int MAX_SOURCE = 2000;
    static final int MAX_TRANSLATION = 4000;

    /** One request to the machine: few enough that a free service's daily count lasts. */
    static final int BATCH_TEXTS = 30;

    static final int BATCH_CHARS = 6000;

    /** The most sentences one call may queue. */
    static final int MAX_QUEUED = 2000;

    /** A sentence the machine could not do is not sent again for this long. */
    static final long REFUSED_MS = 24 * 60 * 60 * 1000L;

    private final UiTranslationRepository repository;

    /** The languages the site is offered in besides English: a setting, not a list in code. */
    private final ContentTranslationConfig config;

    /** The service that translates typed content: the site's own sentences use the same one. */
    private final MachineTranslator machine;

    private final TransactionTemplate newTx;
    private final boolean enabled;
    private final boolean background;

    /** Sentences waiting for the machine, per language, and the ones it refused (hash to time). */
    private final Map<String, Set<String>> waiting = new ConcurrentHashMap<>();

    private final Map<String, Long> refused = new ConcurrentHashMap<>();
    private final AtomicBoolean running = new AtomicBoolean();
    private final ExecutorService worker =
            Executors.newSingleThreadExecutor(
                    r -> {
                        Thread t = new Thread(r, "ui-translation");
                        t.setDaemon(true);
                        return t;
                    });

    public UiTranslationServiceImpl(
            UiTranslationRepository repository,
            ContentTranslationConfig config,
            MachineTranslator machine,
            PlatformTransactionManager txManager,
            @Value("${app.content-translation.enabled:true}") boolean enabled,
            @Value("${app.content-translation.background:true}") boolean background) {
        this.repository = repository;
        this.config = config;
        this.machine = machine;
        this.enabled = enabled;
        this.background = background;
        this.newTx = new TransactionTemplate(txManager);
        this.newTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @PreDestroy
    void stop() {
        worker.shutdownNow();
    }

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
        row.setOrigin(UiTranslation.Origin.ADMIN);
        return entry(repository.saveAndFlush(row));
    }

    @Override
    public MachineAnswer translateByMachine(String locale, List<String> sources) {
        String l = checked(locale);
        if (!enabled || !machine.isConfigured()) return new MachineAnswer(0, false);
        Set<String> known =
                repository.findByLocaleOrderByUpdatedAtDesc(l).stream()
                        .map(UiTranslation::getSourceHash)
                        .collect(Collectors.toSet());
        long now = System.currentTimeMillis();
        refused.values().removeIf(at -> at + REFUSED_MS <= now);
        Set<String> queue = waiting.computeIfAbsent(l, k -> ConcurrentHashMap.newKeySet());
        for (String source : sources == null ? List.<String>of() : sources) {
            String s = source == null ? "" : source.trim();
            if (s.isEmpty() || s.length() > MAX_SOURCE || queue.size() >= MAX_QUEUED) continue;
            String hash = hash(s);
            if (known.contains(hash) || refused.containsKey(l + hash)) continue;
            queue.add(s);
        }
        int queued = queue.size();
        if (queued > 0) {
            if (background) worker.execute(this::drain);
            else drain();
        }
        return new MachineAnswer(queued, true);
    }

    /** Translates what waits, a batch at a time, until nothing waits or the service is busy. */
    void drain() {
        if (!running.compareAndSet(false, true)) return;
        try {
            for (Map.Entry<String, Set<String>> e : waiting.entrySet()) {
                while (!e.getValue().isEmpty()) {
                    if (!batch(e.getKey(), e.getValue())) return;
                }
            }
        } finally {
            running.set(false);
        }
    }

    /** One request; false when the service did not answer, so the rest waits for the next call. */
    private boolean batch(String locale, Set<String> queue) {
        List<String> texts = new ArrayList<>();
        int chars = 0;
        for (String s : queue) {
            if (texts.size() >= BATCH_TEXTS
                    || (!texts.isEmpty() && chars + s.length() > BATCH_CHARS)) break;
            texts.add(s);
            chars += s.length();
        }
        String language = config.languages().get(locale);
        List<String> translated;
        try {
            translated = machine.translate(locale, language, texts, 120000);
        } catch (RuntimeException e) {
            // Unreachable, used up for the day or overloaded: that says nothing about the
            // sentences. They are dropped from the queue and sent again when an admin next opens
            // the list.
            log.warn(
                    "Machine translation is not answering ({} site sentences wait): {}",
                    queue.size(),
                    e.getMessage());
            queue.clear();
            return false;
        }
        for (int i = 0; i < texts.size(); i++) {
            String source = texts.get(i);
            String t = translated != null && i < translated.size() ? translated.get(i) : null;
            queue.remove(source);
            String hash = hash(source);
            // The same checks as typed content: a changed {1} or {{name}}, an echo of the English
            // or another script is never shown.
            if (!ContentTranslationServiceImpl.usable(locale, source, t)) {
                refused.put(locale + hash, System.currentTimeMillis());
                continue;
            }
            try {
                newTx.executeWithoutResult(
                        tx -> {
                            // An admin typed it meanwhile: their wording stands.
                            if (repository.findByLocaleAndSourceHash(locale, hash).isPresent())
                                return;
                            repository.saveAndFlush(
                                    UiTranslation.builder()
                                            .locale(locale)
                                            .sourceHash(hash)
                                            .sourceText(source)
                                            .translatedText(t.trim())
                                            .origin(UiTranslation.Origin.MACHINE)
                                            .build());
                        });
            } catch (RuntimeException e) {
                log.debug("Site translation saved meanwhile: {}", e.getMessage());
            }
        }
        return true;
    }

    private String checked(String locale) {
        if (locale == null || !config.languages().containsKey(locale.trim()))
            throw new BusinessException("Unknown language: " + locale);
        return locale.trim();
    }

    private static Entry entry(UiTranslation t) {
        return new Entry(
                t.getLocale(),
                t.getSourceText(),
                t.getTranslatedText(),
                t.getOrigin().name(),
                t.getUpdatedAt());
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
