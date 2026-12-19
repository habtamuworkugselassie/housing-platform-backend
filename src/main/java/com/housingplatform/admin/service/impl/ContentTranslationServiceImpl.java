package com.housingplatform.admin.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.housingplatform.admin.domain.ContentTranslation;
import com.housingplatform.admin.domain.ContentTranslation.Origin;
import com.housingplatform.admin.domain.ContentTranslation.Status;
import com.housingplatform.admin.dto.ContentTranslationDtos.ContentEntry;
import com.housingplatform.admin.dto.ContentTranslationDtos.ContentList;
import com.housingplatform.admin.repository.ContentTranslationRepository;
import com.housingplatform.admin.service.ContentTranslationConfig;
import com.housingplatform.admin.service.ContentTranslationService;
import com.housingplatform.admin.service.MachineTranslator;
import com.housingplatform.shared.exception.BusinessException;
import jakarta.annotation.PreDestroy;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** See {@link ContentTranslationService}. */
@Service
@Slf4j
public class ContentTranslationServiceImpl implements ContentTranslationService {

    static final int MAX_SOURCE = 4000;
    static final int MAX_TRANSLATION = 8000;
    static final int MAX_ATTEMPTS = 5;
    private static final int BATCH_TEXTS = 20;
    private static final int BATCH_CHARS = 6000;

    private static final Pattern LATIN_WORD = Pattern.compile("[A-Za-z]{3,}");
    private static final Pattern ETHIOPIC = Pattern.compile("[\\u1200-\\u139F]");
    private static final Pattern NOT_PROSE =
            Pattern.compile("^(https?://\\S+|\\S+@\\S+\\.\\S+|[A-Z0-9_\\-]+)$");

    private final ContentTranslationRepository repository;
    private final MachineTranslator machine;
    private final ContentTranslationConfig config;
    private final TransactionTemplate newTx;
    private final boolean enabled;
    private final boolean background;
    private final int readBudgetMs;
    private final int readMaxTexts;
    private final int readMaxChars;

    /** Texts a reader's request is translating right now: a second reader does not ask again. */
    private final Set<String> inFlight = ConcurrentHashMap.newKeySet();

    private final AtomicBoolean draining = new AtomicBoolean();
    private final ExecutorService worker =
            Executors.newSingleThreadExecutor(
                    r -> {
                        Thread t = new Thread(r, "content-translation");
                        t.setDaemon(true);
                        return t;
                    });

    public ContentTranslationServiceImpl(
            ContentTranslationRepository repository,
            MachineTranslator machine,
            ContentTranslationConfig config,
            PlatformTransactionManager txManager,
            @Value("${app.content-translation.enabled:true}") boolean enabled,
            @Value("${app.content-translation.background:true}") boolean background,
            @Value("${app.content-translation.read-budget-ms:5000}") int readBudgetMs,
            @Value("${app.content-translation.read-max-texts:12}") int readMaxTexts,
            @Value("${app.content-translation.read-max-chars:2500}") int readMaxChars) {
        this.repository = repository;
        this.machine = machine;
        this.config = config;
        this.enabled = enabled;
        this.background = background;
        this.readBudgetMs = readBudgetMs;
        this.readMaxTexts = readMaxTexts;
        this.readMaxChars = readMaxChars;
        this.newTx = new TransactionTemplate(txManager);
        this.newTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @PreDestroy
    void stop() {
        worker.shutdownNow();
    }

    @Override
    public boolean supports(String locale) {
        return enabled && locale != null && config.languages().containsKey(locale.trim());
    }

    /** A machine's answer worth showing: something, in the language's own script, not an echo. */
    static boolean usable(String code, String source, String translated) {
        if (translated == null || translated.isBlank() || translated.length() > MAX_TRANSLATION)
            return false;
        if (translated.trim().equalsIgnoreCase(source.trim())) return false;
        boolean ethiopic = "am".equals(code) || "ti".equals(code);
        return !ethiopic || ETHIOPIC.matcher(translated).find();
    }

    /** Text worth translating: English prose, not a link, a code or text already in Amharic. */
    static boolean translatable(String text) {
        if (text == null) return false;
        String t = text.trim();
        return t.length() <= MAX_SOURCE
                && LATIN_WORD.matcher(t).find()
                && !ETHIOPIC.matcher(t).find()
                && !NOT_PROSE.matcher(t).matches();
    }

    @Override
    public Map<String, String> lookupAndQueue(String locale, Collection<String> texts) {
        Map<String, String> out = new HashMap<>();
        if (!supports(locale) || texts == null || texts.isEmpty()) return out;
        String l = locale.trim();
        List<ContentTranslation> waiting = find(l, texts, out);
        if (waiting.isEmpty()) return out;
        if (config.translateOnRead() && machine.isConfigured()) translateNow(l, waiting, out);
        translateSoon();
        return out;
    }

    /**
     * Fills {@code known} with the translations there are, queues the texts never seen, and returns
     * the rows that still wait for the machine.
     */
    private List<ContentTranslation> find(
            String locale, Collection<String> texts, Map<String, String> known) {
        Map<String, String> byHash = new LinkedHashMap<>();
        for (String text : texts) {
            if (!translatable(text)) continue;
            String t = text.trim();
            byHash.putIfAbsent(UiTranslationServiceImpl.hash(t), t);
        }
        List<ContentTranslation> waiting = new ArrayList<>();
        if (byHash.isEmpty()) return waiting;
        for (ContentTranslation row :
                repository.findByLocaleAndSourceHashIn(locale, byHash.keySet())) {
            String source = byHash.remove(row.getSourceHash());
            if (source == null) continue;
            if (row.getStatus() == Status.DONE
                    && row.getTranslatedText() != null
                    && !row.getTranslatedText().isBlank()) {
                known.put(source, row.getTranslatedText());
            } else if (row.getStatus() == Status.PENDING) {
                waiting.add(row);
            }
        }
        // What is left has never been seen: it waits for the machine. Two readers can ask for the
        // same text at once; the second insert is refused by the unique key and that is fine.
        byHash.forEach(
                (hash, source) -> {
                    try {
                        waiting.add(
                                newTx.execute(
                                        tx ->
                                                repository.saveAndFlush(
                                                        ContentTranslation.builder()
                                                                .locale(locale)
                                                                .sourceHash(hash)
                                                                .sourceText(source)
                                                                .build())));
                    } catch (RuntimeException e) {
                        log.debug("Content translation already queued: {}", e.getMessage());
                    }
                });
        return waiting;
    }

    /**
     * Translates what fits in the reader's patience: a few short texts, within a time limit. The
     * rest, and everything when the machine is slow or down, is left to the background.
     */
    private void translateNow(
            String locale, List<ContentTranslation> waiting, Map<String, String> out) {
        List<ContentTranslation> batch = new ArrayList<>();
        int chars = 0;
        for (ContentTranslation row : waiting) {
            int length = row.getSourceText().length();
            if (batch.size() >= readMaxTexts || chars + length > readMaxChars) continue;
            if (!inFlight.add(locale + ':' + row.getSourceHash())) continue;
            batch.add(row);
            chars += length;
        }
        if (batch.isEmpty()) return;
        try {
            List<String> translated =
                    machine.translate(
                            locale,
                            config.languages().get(locale),
                            batch.stream().map(ContentTranslation::getSourceText).toList(),
                            readBudgetMs);
            for (int i = 0; i < batch.size(); i++) {
                ContentTranslation row = batch.get(i);
                String t = i < translated.size() ? translated.get(i) : null;
                if (!usable(locale, row.getSourceText(), t)) continue;
                if (store(row, t.trim())) out.put(row.getSourceText(), t.trim());
            }
        } catch (RuntimeException e) {
            log.debug("Translating while reading gave up: {}", e.getMessage());
        } finally {
            batch.forEach(row -> inFlight.remove(locale + ':' + row.getSourceHash()));
        }
    }

    private boolean store(ContentTranslation row, String translated) {
        try {
            newTx.executeWithoutResult(
                    tx -> {
                        ContentTranslation fresh = repository.findById(row.getId()).orElse(null);
                        // An admin wrote it meanwhile, or it was removed: their word stands.
                        if (fresh == null || fresh.getStatus() != Status.PENDING) return;
                        fresh.setTranslatedText(translated);
                        fresh.setStatus(Status.DONE);
                        fresh.setOrigin(Origin.MACHINE);
                        fresh.setAttempts(fresh.getAttempts() + 1);
                        repository.saveAndFlush(fresh);
                    });
            return true;
        } catch (RuntimeException e) {
            log.debug("Content translation changed meanwhile: {}", e.getMessage());
            return false;
        }
    }

    @Override
    public void localize(JsonNode body, String locale) {
        if (body == null || !supports(locale)) return;
        String l = locale.trim();
        Map<String, List<Consumer<String>>> targets = new LinkedHashMap<>();
        collect(body, l, (text, setter) -> add(targets, text, setter));
        if (targets.isEmpty()) return;
        Map<String, String> known = lookupAndQueue(l, targets.keySet());
        known.forEach(
                (source, translated) ->
                        targets.getOrDefault(source, List.of())
                                .forEach(set -> set.accept(translated)));
    }

    @Override
    public void queueSaved(JsonNode body) {
        if (body == null || !enabled || !config.translateOnSave()) return;
        boolean queued = false;
        for (String locale : config.languages().keySet()) {
            Map<String, List<Consumer<String>>> targets = new LinkedHashMap<>();
            collect(body, locale, (text, setter) -> add(targets, text, setter));
            if (targets.isEmpty()) continue;
            queued |= !find(locale, targets.keySet(), new HashMap<>()).isEmpty();
        }
        if (queued) translateSoon();
    }

    /** Walks a response and hands over every piece of typed text in a field that is switched on. */
    private void collect(JsonNode node, String locale, BiConsumer<String, Consumer<String>> found) {
        if (node instanceof ObjectNode object) {
            List<String> names = new ArrayList<>();
            object.fieldNames().forEachRemaining(names::add);
            for (String name : names) {
                JsonNode value = object.get(name);
                if (value.isTextual()) {
                    String text = value.asText();
                    if (translatable(text)
                            && config.fieldEnabled(name, text)
                            && !hasOwn(object, name, locale))
                        found.accept(text, t -> object.put(name, t));
                    continue;
                }
                if (value instanceof ArrayNode array
                        && !array.isEmpty()
                        && array.get(0).isTextual()) {
                    for (int i = 0; i < array.size(); i++) {
                        if (!array.get(i).isTextual()) continue;
                        String text = array.get(i).asText();
                        if (!translatable(text) || !config.fieldEnabled(name, text)) continue;
                        int at = i;
                        found.accept(text, t -> array.set(at, t));
                    }
                    continue;
                }
                collect(value, locale, found);
            }
        } else if (node instanceof ArrayNode array) {
            array.forEach(item -> collect(item, locale, found));
        }
    }

    /**
     * A field whose translation the seller typed themselves (descriptionAm beside descriptionEn) is
     * left to the reader's page, which shows the seller's wording.
     */
    private static boolean hasOwn(ObjectNode object, String name, String locale) {
        String base = name.endsWith("En") ? name.substring(0, name.length() - 2) : name;
        String suffix = Character.toUpperCase(locale.charAt(0)) + locale.substring(1);
        JsonNode own = object.get(base + suffix);
        return own != null && own.isTextual() && !own.asText().isBlank();
    }

    private static void add(
            Map<String, List<Consumer<String>>> targets, String text, Consumer<String> setter) {
        if (!translatable(text)) return;
        // Text with spaces around it is looked up trimmed and written back with them.
        String trimmed = text.trim();
        Consumer<String> set =
                trimmed.length() == text.length()
                        ? setter
                        : t -> setter.accept(text.replace(trimmed, t));
        targets.computeIfAbsent(trimmed, k -> new ArrayList<>()).add(set);
    }

    @Scheduled(
            fixedDelayString = "${app.content-translation.tick-ms:60000}",
            initialDelayString = "120000")
    public void translatePendingOnSchedule() {
        try {
            translatePending();
        } catch (RuntimeException e) {
            log.warn("Content translation run failed: {}", e.getMessage());
        }
    }

    @Override
    public void translateSoon() {
        if (!background || !enabled || !machine.isConfigured()) return;
        if (!draining.compareAndSet(false, true)) return;
        worker.execute(
                () -> {
                    try {
                        for (int round = 0; round < 500 && translatePending() > 0; round++) {
                            // until nothing waits, or a round translates nothing
                        }
                    } catch (RuntimeException e) {
                        log.warn("Content translation run failed: {}", e.getMessage());
                    } finally {
                        draining.set(false);
                    }
                });
    }

    @Override
    public int translatePending() {
        if (!enabled || !machine.isConfigured()) return 0;
        List<ContentTranslation> batch = new ArrayList<>();
        int chars = 0;
        for (ContentTranslation row :
                repository.findByStatusOrderByCreatedAtAsc(
                        Status.PENDING, PageRequest.of(0, BATCH_TEXTS))) {
            if (!batch.isEmpty()
                    && (chars + row.getSourceText().length() > BATCH_CHARS
                            || !row.getLocale().equals(batch.get(0).getLocale()))) break;
            batch.add(row);
            chars += row.getSourceText().length();
        }
        if (batch.isEmpty()) return 0;
        String locale = batch.get(0).getLocale();
        String language = config.languages().get(locale);
        List<String> translated = null;
        if (language != null) {
            try {
                translated =
                        machine.translate(
                                locale,
                                language,
                                batch.stream().map(ContentTranslation::getSourceText).toList(),
                                60000);
            } catch (RuntimeException e) {
                log.warn(
                        "Machine translation failed for {} texts: {}",
                        batch.size(),
                        e.getMessage());
            }
        }
        int done = 0;
        for (int i = 0; i < batch.size(); i++) {
            ContentTranslation row = batch.get(i);
            String t = translated != null && i < translated.size() ? translated.get(i) : null;
            row.setAttempts(row.getAttempts() + 1);
            if (usable(locale, row.getSourceText(), t)) {
                row.setTranslatedText(t.trim());
                row.setStatus(Status.DONE);
                row.setOrigin(Origin.MACHINE);
                done++;
            } else if (language == null || row.getAttempts() >= MAX_ATTEMPTS) {
                // A language that was taken off the list, or text the machine cannot do.
                row.setStatus(Status.FAILED);
            }
            try {
                newTx.executeWithoutResult(tx -> repository.saveAndFlush(row));
            } catch (RuntimeException e) {
                // An admin corrected the row meanwhile: their wording stands.
                log.debug("Content translation changed meanwhile: {}", e.getMessage());
            }
        }
        return done;
    }

    @Override
    public ContentList list(String locale, String status, String query) {
        String l = checked(locale);
        Status wanted = null;
        if (status != null && !status.isBlank()) {
            try {
                wanted = Status.valueOf(status.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new BusinessException("Unknown status: " + status);
            }
        }
        String q = query == null ? "" : query.trim().toLowerCase(Locale.ROOT);
        PageRequest page = PageRequest.of(0, 500);
        List<ContentTranslation> rows =
                wanted == null
                        ? repository.findByLocaleOrderByUpdatedAtDesc(l, page)
                        : repository.findByLocaleAndStatusOrderByUpdatedAtDesc(l, wanted, page);
        List<ContentEntry> entries =
                rows.stream()
                        .filter(
                                r ->
                                        q.isEmpty()
                                                || r.getSourceText()
                                                        .toLowerCase(Locale.ROOT)
                                                        .contains(q)
                                                || (r.getTranslatedText() != null
                                                        && r.getTranslatedText().contains(q)))
                        .limit(200)
                        .map(ContentTranslationServiceImpl::entry)
                        .toList();
        return new ContentList(
                entries,
                repository.countByLocaleAndStatus(l, Status.PENDING),
                repository.countByLocaleAndStatus(l, Status.FAILED),
                machine.isConfigured());
    }

    @Override
    public ContentEntry save(UUID id, String translation) {
        ContentTranslation row =
                repository
                        .findById(id)
                        .orElseThrow(() -> new BusinessException("This text is no longer listed."));
        String t = translation == null ? "" : translation.trim();
        if (t.length() > MAX_TRANSLATION)
            throw new BusinessException(
                    "The translation is too long (at most " + MAX_TRANSLATION + " characters).");
        if (t.isEmpty()) {
            row.setTranslatedText(null);
            row.setStatus(Status.PENDING);
            row.setOrigin(Origin.MACHINE);
            row.setAttempts(0);
        } else {
            row.setTranslatedText(t);
            row.setStatus(Status.DONE);
            row.setOrigin(Origin.ADMIN);
        }
        return entry(repository.saveAndFlush(row));
    }

    private String checked(String locale) {
        if (locale == null || !config.languages().containsKey(locale.trim()))
            throw new BusinessException("Unknown language: " + locale);
        return locale.trim();
    }

    private static ContentEntry entry(ContentTranslation t) {
        return new ContentEntry(
                t.getId(),
                t.getLocale(),
                t.getSourceText(),
                t.getTranslatedText(),
                t.getStatus().name(),
                t.getOrigin().name(),
                t.getUpdatedAt());
    }
}
