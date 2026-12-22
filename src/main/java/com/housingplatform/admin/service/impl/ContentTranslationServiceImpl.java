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
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.metamodel.Attribute;
import jakarta.persistence.metamodel.EntityType;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/** See {@link ContentTranslationService}. */
@Service
@Slf4j
public class ContentTranslationServiceImpl implements ContentTranslationService {

    /** Long enough for a whole agreement or letter template. */
    static final int MAX_SOURCE = 20000;

    static final int MAX_TRANSLATION = 40000;
    static final int MAX_ATTEMPTS = 5;

    /** The status an admin asks for to see everything that has no translation. */
    static final String MISSING = "MISSING";

    // Larger batches mean fewer requests: a free AI service counts requests per minute.
    private static final int BATCH_TEXTS = 30;
    private static final int BATCH_CHARS = 9000;

    private static final Pattern LATIN_WORD = Pattern.compile("[A-Za-z]{3,}");
    private static final Pattern ETHIOPIC = Pattern.compile("[\\u1200-\\u139F]");

    /**
     * A place in a template where a value is filled in later: {{buyerName}}, {{#section}} and
     * {{/section}}, ${amount}, {1}, %s; and an email address or a link. A translation must carry
     * every one exactly as written, or the value would be missing from what the reader gets.
     */
    private static final Pattern PLACEHOLDER =
            Pattern.compile(
                    "\\{\\{[#^/]?\\s*[\\w.]+\\s*}}|\\$\\{[\\w.]+}|\\{\\d+}|%\\d*\\$?[sd]"
                            // An email address or a link inside a sentence is kept the same way:
                            // translated, it would reach nobody.
                            + "|[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)+"
                            + "|https?://[A-Za-z0-9\\-._~:/?#\\[\\]@!$&'()*+,;=%]*[A-Za-z0-9/]");

    /** How long a text the service failed on steps aside for the others. */
    private static final long HOLD_BACK_MS = 10 * 60 * 1000L;

    /** A request an admin waits for must answer before the web server gives up on it. */
    private static final int RETRY_TIMEOUT_MS = 50000;

    private static final java.util.function.Supplier<BusinessException> GONE =
            () -> new BusinessException("This text is no longer listed.");

    /** The wait after a round that translated nothing, and how many such rounds end a run. */
    private static final long DRAIN_PAUSE_MS = 15000L;

    private static final int DRAIN_IDLE_ROUNDS = 8;

    /** After a failed try while a page loads, readers stop asking the machine for this long. */
    private static final long READS_WAIT_MS = 60000L;

    private final java.util.concurrent.Semaphore readGate = new java.util.concurrent.Semaphore(1);
    private final java.util.concurrent.atomic.AtomicLong readsWaitUntil =
            new java.util.concurrent.atomic.AtomicLong();

    private final Map<UUID, Long> heldBack = new java.util.concurrent.ConcurrentHashMap<>();

    private static final Pattern FILE_NAME = Pattern.compile("\\.[A-Za-z0-9]{2,5}$");

    private static final Pattern ONE_WORD_LABEL = Pattern.compile("^[A-Z][a-z]{2,}$");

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

    /** Text of entity fields saved since the last time it was queued. */
    private final Queue<String> saved = new ConcurrentLinkedQueue<>();

    @PersistenceContext private EntityManager entityManager;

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
    /** The placeholders of a text, sorted, so two texts can be compared whatever their order. */
    static List<String> placeholders(String text) {
        List<String> out = new ArrayList<>();
        if (text == null) return out;
        java.util.regex.Matcher m = PLACEHOLDER.matcher(text);
        while (m.find()) out.add(m.group());
        java.util.Collections.sort(out);
        return out;
    }

    static boolean usable(String code, String source, String translated) {
        return refusal(code, source, translated) == null;
    }

    /** Why a machine's answer is not shown, in words an admin can act on; null when it is fine. */
    static String refusal(String code, String source, String translated) {
        if (translated == null || translated.isBlank())
            return "The machine gave no translation for this text.";
        if (translated.length() > MAX_TRANSLATION) return "The machine's answer is too long.";
        if (translated.trim().equalsIgnoreCase(source.trim()))
            return "The machine returned the English unchanged.";
        // A translation that changed, dropped or added a placeholder is never shown.
        List<String> needed = placeholders(source);
        List<String> got = placeholders(translated);
        if (!needed.equals(got)) {
            List<String> lost = new ArrayList<>(needed);
            for (String g : got) lost.remove(g);
            List<String> added = new ArrayList<>(got);
            for (String n : needed) added.remove(n);
            return "The machine changed the placeholders"
                    + (lost.isEmpty() ? "" : " (missing: " + String.join(" ", lost) + ")")
                    + (added.isEmpty()
                            ? ""
                            : " (not in the English: " + String.join(" ", added) + ")")
                    + ".";
        }
        boolean ethiopic = "am".equals(code) || "ti".equals(code);
        if (ethiopic && !ETHIOPIC.matcher(translated).find())
            return "The machine's answer is not written in the language.";
        // A letter of some other writing system slipped in (it happens inside a long name).
        if (ethiopic && foreignLetter(translated))
            return "The machine's answer has letters of another script in it.";
        return null;
    }

    /**
     * The machine gave the text back unchanged: a company's or a product's name, which stays in
     * Latin letters. It is settled as it is, so it is not asked for again and again; an admin can
     * still type an Amharic form for it.
     */
    static boolean keptAsItIs(String source, String translated) {
        return translated != null
                && translated.trim().equals(source.trim())
                && source.trim().length() <= 120
                && placeholders(source).isEmpty();
    }

    private static boolean foreignLetter(String text) {
        return text.codePoints()
                .filter(Character::isLetter)
                .mapToObj(Character.UnicodeScript::of)
                .anyMatch(
                        script ->
                                script != Character.UnicodeScript.ETHIOPIC
                                        && script != Character.UnicodeScript.LATIN
                                        && script != Character.UnicodeScript.COMMON
                                        && script != Character.UnicodeScript.INHERITED);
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
        return lookup(locale, texts, t -> true);
    }

    /**
     * Text a public page shows that can be taken for a sentence without knowing its field: several
     * words, and not a file name. A single word may be a value the apps compare (a type, a category
     * key), so it is translated only through a field that is switched on.
     */
    static boolean readsAsProse(String text) {
        String t = text == null ? "" : text.trim();
        if (!translatable(t) || FILE_NAME.matcher(t).find()) return false;
        // Several words, or one word written as a name or a label is (Gerji, Parking): a value
        // the apps compare is in capitals or in small letters (AVAILABLE, project, m2).
        return t.indexOf(' ') > 0 || ONE_WORD_LABEL.matcher(t).matches();
    }

    private Map<String, String> lookup(
            String locale, Collection<String> texts, Predicate<String> queueNew) {
        Map<String, String> out = new HashMap<>();
        if (!supports(locale) || texts == null || texts.isEmpty()) return out;
        String l = locale.trim();
        List<ContentTranslation> waiting = find(l, texts, out, queueNew);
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
            String locale,
            Collection<String> texts,
            Map<String, String> known,
            Predicate<String> queueNew) {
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
                // Sent back to be done again: the earlier wording is shown meanwhile.
                if (row.getTranslatedText() != null && !row.getTranslatedText().isBlank())
                    known.put(source, row.getTranslatedText());
                waiting.add(row);
            }
        }
        // What is left has never been seen: it waits for the machine. Two readers can ask for the
        // same text at once; the second insert is refused by the unique key and that is fine.
        byHash.forEach(
                (hash, source) -> {
                    if (!queueNew.test(source)) return;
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
        // One reader at a time asks the machine, and none for a while after it failed: every
        // page view asking by itself used up the service's requests and starved the background
        // run, so nothing got translated. The others are served by that run.
        if (System.currentTimeMillis() < readsWaitUntil.get() || !readGate.tryAcquire()) {
            batch.forEach(row -> inFlight.remove(locale + ':' + row.getSourceHash()));
            return;
        }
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
                if (!usable(locale, row.getSourceText(), t) && !keptAsItIs(row.getSourceText(), t))
                    continue;
                if (store(row, t.trim())) out.put(row.getSourceText(), t.trim());
            }
        } catch (RuntimeException e) {
            readsWaitUntil.set(System.currentTimeMillis() + READS_WAIT_MS);
            log.debug("Translating while reading gave up: {}", e.getMessage());
        } finally {
            readGate.release();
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
        // What a visitor reads is translated by itself: a sentence never seen before is queued
        // here (and done at once when it fits the reader's patience), so nobody has to press
        // anything. With that setting off, only text queued from a switched-on field is known.
        boolean learn = enabled && config.translateOnRead();
        Map<String, String> known = lookup(l, targets.keySet(), t -> learn && readsAsProse(t));
        known.forEach(
                (source, translated) ->
                        targets.getOrDefault(source, List.of())
                                .forEach(set -> set.accept(translated)));
    }

    @Override
    public void textsSaved(Collection<String> texts) {
        if (texts == null || texts.isEmpty() || !enabled || !config.translateOnSave()) return;
        saved.addAll(texts);
        if (!background) return;
        worker.execute(this::drainSaved);
    }

    /** Queues what was saved since the last time, for every language, and asks the machine. */
    public void drainSaved() {
        List<String> texts = new ArrayList<>();
        for (String t = saved.poll(); t != null; t = saved.poll()) texts.add(t);
        if (texts.isEmpty()) return;
        try {
            if (queueForEveryLanguage(texts) > 0) translateSoon();
        } catch (RuntimeException e) {
            log.warn("Could not queue saved text for translation: {}", e.getMessage());
        }
    }

    private int queueForEveryLanguage(Collection<String> texts) {
        int waiting = 0;
        for (String locale : config.languages().keySet()) {
            waiting += find(locale, texts, new HashMap<>(), t -> true).size();
        }
        return waiting;
    }

    @Override
    public void queueExistingSoon() {
        if (!background || !enabled) return;
        worker.execute(
                () -> {
                    try {
                        queueExisting();
                    } catch (RuntimeException e) {
                        log.warn(
                                "Could not queue existing text for translation: {}",
                                e.getMessage());
                    }
                    translateSoon();
                });
    }

    @Override
    public int queueExisting() {
        if (!enabled) return 0;
        int waiting = 0;
        for (String field : config.enabledFields()) {
            int dot = field.indexOf('.');
            String entity = field.substring(0, dot);
            String attribute = field.substring(dot + 1);
            try {
                List<String> values = newTx.execute(tx -> valuesOf(entity, attribute));
                for (int from = 0; from < values.size(); from += 200) {
                    waiting +=
                            queueForEveryLanguage(
                                    values.subList(from, Math.min(values.size(), from + 200)));
                }
            } catch (RuntimeException e) {
                log.warn("Could not read {} for translation: {}", field, e.getMessage());
            }
        }
        return waiting;
    }

    /** Every different value a text field of an entity holds. The names come from the entities. */
    private List<String> valuesOf(String entity, String attribute) {
        EntityType<?> type =
                entityManager.getMetamodel().getEntities().stream()
                        .filter(e -> e.getName().equals(entity))
                        .findFirst()
                        .orElse(null);
        if (type == null) return List.of();
        Attribute<?, ?> a;
        try {
            a = type.getAttribute(attribute);
        } catch (IllegalArgumentException e) {
            return List.of();
        }
        String query =
                a.isCollection()
                        ? "SELECT DISTINCT v FROM " + entity + " e JOIN e." + attribute + " v"
                        : "SELECT DISTINCT e."
                                + attribute
                                + " FROM "
                                + entity
                                + " e WHERE e."
                                + attribute
                                + " IS NOT NULL";
        return entityManager.createQuery(query, String.class).getResultList().stream()
                .filter(ContentTranslationServiceImpl::translatable)
                .toList();
    }

    /** Walks a response and hands over every piece of prose in it. */
    private void collect(JsonNode node, String locale, BiConsumer<String, Consumer<String>> found) {
        if (node instanceof ObjectNode object) {
            List<String> names = new ArrayList<>();
            object.fieldNames().forEachRemaining(names::add);
            for (String name : names) {
                JsonNode value = object.get(name);
                if (value.isTextual()) {
                    String text = value.asText();
                    if (translatable(text) && !hasOwn(object, name, locale))
                        found.accept(text, t -> object.put(name, t));
                    continue;
                }
                collect(value, locale, found);
            }
        } else if (node instanceof ArrayNode array) {
            for (int i = 0; i < array.size(); i++) {
                JsonNode item = array.get(i);
                if (item.isTextual()) {
                    int at = i;
                    if (translatable(item.asText()))
                        found.accept(item.asText(), t -> array.set(at, t));
                } else {
                    collect(item, locale, found);
                }
            }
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
        // Each tick takes the work up again, so a pause (a busy service, a restart) never ends it.
        if (background) {
            translateSoon();
            return;
        }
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
                        drain(DRAIN_PAUSE_MS);
                    } catch (RuntimeException e) {
                        log.warn("Content translation run failed: {}", e.getMessage());
                    } finally {
                        draining.set(false);
                    }
                });
    }

    /**
     * Translates batch after batch until nothing waits. A round that translates nothing (the
     * service is busy, or its answers were refused) is followed by a pause and another try, not by
     * giving up: stopping at the first one left everything behind it untranslated. Returns how many
     * were done.
     */
    public int drain(long pauseMs) {
        int total = 0;
        int idle = 0;
        for (int round = 0; round < 5000; round++) {
            int done = round();
            if (done < 0) break; // nothing waits
            total += done;
            if (done > 0) {
                idle = 0;
                continue;
            }
            // Enough tries in a row with nothing done: the next tick takes it up again.
            if (++idle >= DRAIN_IDLE_ROUNDS) break;
            try {
                Thread.sleep(pauseMs);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                break;
            }
        }
        return total;
    }

    @Override
    public long waiting() {
        return count(Status.PENDING);
    }

    @Override
    public Map<String, Long> progress() {
        Map<String, Long> out = new LinkedHashMap<>();
        out.put("waiting", count(Status.PENDING));
        out.put("translated", count(Status.DONE));
        out.put("failed", count(Status.FAILED));
        return out;
    }

    private long count(Status status) {
        long n = 0;
        for (String locale : config.languages().keySet())
            n += repository.countByLocaleAndStatus(locale, status);
        return n;
    }

    @Override
    public int translatePending() {
        return Math.max(0, round());
    }

    /** One batch; how many were translated, or -1 when nothing waits. */
    private int round() {
        if (!enabled || !machine.isConfigured()) return -1;
        List<ContentTranslation> batch = new ArrayList<>();
        int chars = 0;
        long now = System.currentTimeMillis();
        heldBack.values().removeIf(until -> until <= now);
        for (ContentTranslation row :
                repository.findByStatusOrderByCreatedAtAsc(
                        Status.PENDING, PageRequest.of(0, BATCH_TEXTS * 5))) {
            // A text the service just failed on waits its turn, so it cannot block the others.
            if (heldBack.containsKey(row.getId())) continue;
            if (batch.size() >= BATCH_TEXTS) break;
            if (!batch.isEmpty()
                    && (chars + row.getSourceText().length() > BATCH_CHARS
                            || !row.getLocale().equals(batch.get(0).getLocale()))) break;
            batch.add(row);
            chars += row.getSourceText().length();
        }
        if (batch.isEmpty()) return -1;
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
                                chars > BATCH_CHARS ? 180000 : 60000);
            } catch (RuntimeException e) {
                // The service could not be reached or refused (too many requests, no credit).
                // That says nothing about the texts: they keep waiting and are not counted as
                // tried, so a busy hour does not mark everything "could not be translated".
                log.warn(
                        "Machine translation is not answering ({} texts wait): {}",
                        batch.size(),
                        e.getMessage());
                // A busy service (too many requests, overloaded) is asked again for the same texts
                // after a pause. Any other failure is about this batch: it steps aside.
                if (!busy(e))
                    for (ContentTranslation row : batch)
                        heldBack.put(row.getId(), System.currentTimeMillis() + HOLD_BACK_MS);
                return 0;
            }
        }
        int done = 0;
        for (int i = 0; i < batch.size(); i++) {
            ContentTranslation row = batch.get(i);
            String t = translated != null && i < translated.size() ? translated.get(i) : null;
            row.setAttempts(row.getAttempts() + 1);
            if (usable(locale, row.getSourceText(), t) || keptAsItIs(row.getSourceText(), t)) {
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
    public ContentList list(
            String locale, String status, String origin, String query, Pageable page) {
        String l = checked(locale);
        List<Status> statuses = new ArrayList<>();
        if (status != null && !status.isBlank()) {
            String wanted = status.trim().toUpperCase(Locale.ROOT);
            if (wanted.equals(MISSING)) {
                for (Status st : Status.values()) if (st != Status.DONE) statuses.add(st);
            } else {
                try {
                    statuses.add(Status.valueOf(wanted));
                } catch (IllegalArgumentException e) {
                    throw new BusinessException("Unknown status: " + status);
                }
            }
        }
        Origin by = null;
        if (origin != null && !origin.isBlank()) {
            try {
                by = Origin.valueOf(origin.trim().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException e) {
                throw new BusinessException("Unknown origin: " + origin);
            }
        }
        Origin who = by;
        String q = query == null ? "" : query.trim();
        Specification<ContentTranslation> spec =
                (row, cq, cb) -> {
                    List<jakarta.persistence.criteria.Predicate> all = new ArrayList<>();
                    all.add(cb.equal(row.get("locale"), l));
                    if (!statuses.isEmpty()) all.add(row.get("status").in(statuses));
                    if (who != null) {
                        // Who translated it says something only where there is a translation.
                        all.add(cb.equal(row.get("origin"), who));
                        all.add(cb.equal(row.get("status"), Status.DONE));
                    }
                    if (!q.isEmpty()) {
                        String like = "%" + q.toLowerCase(Locale.ROOT).replace("%", "\\%") + "%";
                        all.add(
                                cb.or(
                                        cb.like(cb.lower(row.get("sourceText")), like, '\\'),
                                        cb.like(
                                                row.get("translatedText"),
                                                "%" + q.replace("%", "\\%") + "%",
                                                '\\')));
                    }
                    return cb.and(all.toArray(new jakarta.persistence.criteria.Predicate[0]));
                };
        Page<ContentTranslation> found =
                repository.findAll(
                        spec,
                        PageRequest.of(
                                Math.max(0, page.getPageNumber()),
                                Math.min(Math.max(1, page.getPageSize()), 200),
                                sortOf(page.getSort())));
        return new ContentList(
                found.getContent().stream().map(ContentTranslationServiceImpl::entry).toList(),
                found.getNumber(),
                found.getTotalElements(),
                repository.countByLocaleAndStatus(l, Status.PENDING),
                repository.countByLocaleAndStatus(l, Status.FAILED),
                machine.isConfigured());
    }

    /** The table's column names as the fields they show; newest first when none is asked. */
    private static Sort sortOf(Sort asked) {
        Map<String, String> fields =
                Map.of(
                        "source", "sourceText",
                        "translation", "translatedText",
                        "origin", "origin",
                        "status", "status",
                        "updatedAt", "updatedAt");
        List<Sort.Order> orders = new ArrayList<>();
        for (Sort.Order o : asked) {
            String field = fields.get(o.getProperty());
            if (field != null) orders.add(new Sort.Order(o.getDirection(), field));
        }
        orders.add(Sort.Order.desc("updatedAt"));
        return Sort.by(orders);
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
        if (!t.isEmpty() && !placeholders(row.getSourceText()).equals(placeholders(t))) {
            List<String> needed = placeholders(row.getSourceText());
            throw new BusinessException(
                    "Keep every placeholder, email address and link exactly as it is in the English: "
                            + String.join(" ", new java.util.LinkedHashSet<>(needed)));
        }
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

    @Override
    public ContentEntry retry(UUID id) {
        ContentTranslation row =
                repository
                        .findById(id)
                        .orElseThrow(() -> new BusinessException("This text is no longer listed."));
        if (!enabled || !machine.isConfigured())
            throw new BusinessException(
                    "No translation service is set up on the server. Type the translation here.");
        String language = config.languages().get(row.getLocale());
        if (language == null)
            throw new BusinessException("This language is no longer on the list of languages.");
        // Whatever happens next, the text waits again: the background keeps trying it.
        // While this request asks, the background leaves the text alone: both asking at once
        // made the second save fail.
        heldBack.put(row.getId(), System.currentTimeMillis() + RETRY_TIMEOUT_MS + 10000L);
        row.setStatus(Status.PENDING);
        row.setAttempts(0);
        newTx.executeWithoutResult(tx -> repository.saveAndFlush(row));
        ContentTranslation fresh = repository.findById(id).orElse(row);
        List<String> answer;
        try {
            answer =
                    machine.translate(
                            fresh.getLocale(),
                            language,
                            List.of(fresh.getSourceText()),
                            RETRY_TIMEOUT_MS);
        } catch (RuntimeException e) {
            heldBack.remove(id);
            log.warn("Machine translation failed on a retry: {}", e.getMessage());
            throw new BusinessException(
                    "The translation service did not manage it: "
                            + brief(e.getMessage())
                            + " It stays waiting and is tried again later.");
        }
        String t = answer == null || answer.isEmpty() ? null : answer.get(0);
        String why = refusal(fresh.getLocale(), fresh.getSourceText(), t);
        heldBack.remove(id);
        if (why != null)
            throw new BusinessException(why + " Try again, or type the translation here.");
        String translated = t.trim();
        try {
            return entry(
                    newTx.execute(
                            tx -> {
                                // Read again: the row may have changed while the machine worked.
                                ContentTranslation now = repository.findById(id).orElseThrow(GONE);
                                if (now.getStatus() == Status.DONE) return now;
                                now.setTranslatedText(translated);
                                now.setStatus(Status.DONE);
                                now.setOrigin(Origin.MACHINE);
                                now.setAttempts(1);
                                return repository.saveAndFlush(now);
                            }));
        } catch (org.springframework.dao.OptimisticLockingFailureException e) {
            // Someone else saved it in the same moment (the background, or an admin's wording):
            // theirs stands, and it is shown.
            return entry(newTx.execute(tx -> repository.findById(id).orElseThrow(GONE)));
        }
    }

    @Override
    public int retryAll() {
        heldBack.clear();
        int again = 0;
        for (ContentTranslation row :
                repository.findByStatusOrderByCreatedAtAsc(Status.FAILED, PageRequest.of(0, 500))) {
            row.setStatus(Status.PENDING);
            row.setAttempts(0);
            try {
                newTx.executeWithoutResult(tx -> repository.saveAndFlush(row));
                again++;
            } catch (RuntimeException e) {
                log.debug("Content translation changed meanwhile: {}", e.getMessage());
            }
        }
        translateSoon();
        return again;
    }

    private static boolean busy(RuntimeException e) {
        return e instanceof org.springframework.web.client.RestClientResponseException r
                && (r.getStatusCode().value() == 429 || r.getStatusCode().is5xxServerError());
    }

    /** A service's error in one short line, without the page of JSON some of them send. */
    private static String brief(String message) {
        if (message == null || message.isBlank()) return "no answer.";
        String m = message.replaceAll("\\s+", " ").trim();
        if (m.length() > 200) m = m.substring(0, 200) + "...";
        return m.endsWith(".") ? m : m + ".";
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
