package com.housingplatform.translation.service.impl;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.housingplatform.shared.exception.BusinessException;
import com.housingplatform.translation.domain.ContentTranslation;
import com.housingplatform.translation.domain.ContentTranslation.Origin;
import com.housingplatform.translation.domain.ContentTranslation.Status;
import com.housingplatform.translation.dto.ContentTranslationDtos.ContentEntry;
import com.housingplatform.translation.dto.ContentTranslationDtos.ContentList;
import com.housingplatform.translation.repository.ContentTranslationRepository;
import com.housingplatform.translation.service.ContentTranslationService;
import com.housingplatform.translation.service.MachineTranslator;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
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

    /**
     * The fields of a response that hold text a person typed for readers. Names of companies,
     * buildings and brands are not here: a name stays as it was written.
     */
    static final Set<String> FIELDS =
            Set.of(
                    "title",
                    "description",
                    "descriptionEn",
                    "scopeEn",
                    "address",
                    "amenities",
                    "facilities",
                    "features",
                    "caption",
                    "city",
                    "country",
                    "region",
                    "regions",
                    "serviceArea",
                    "siteLocation",
                    "requiredDocuments",
                    "awardReason",
                    "gradeLicence",
                    "deliverables",
                    "unit",
                    "baseUnit",
                    "nameEn",
                    "labelEn",
                    "categoryNameEn");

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
    private final TransactionTemplate newTx;
    private final boolean enabled;

    public ContentTranslationServiceImpl(
            ContentTranslationRepository repository,
            MachineTranslator machine,
            PlatformTransactionManager txManager,
            @Value("${app.content-translation.enabled:true}") boolean enabled) {
        this.repository = repository;
        this.machine = machine;
        this.enabled = enabled;
        this.newTx = new TransactionTemplate(txManager);
        this.newTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public boolean supports(String locale) {
        return enabled
                && locale != null
                && UiTranslationServiceImpl.LOCALES.contains(locale.trim());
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
        Map<String, String> byHash = new LinkedHashMap<>();
        for (String text : texts) {
            if (!translatable(text)) continue;
            String t = text.trim();
            byHash.putIfAbsent(UiTranslationServiceImpl.hash(t), t);
        }
        if (byHash.isEmpty()) return out;
        for (ContentTranslation row : repository.findByLocaleAndSourceHashIn(l, byHash.keySet())) {
            String source = byHash.remove(row.getSourceHash());
            if (source != null
                    && row.getStatus() == Status.DONE
                    && row.getTranslatedText() != null
                    && !row.getTranslatedText().isBlank()) {
                out.put(source, row.getTranslatedText());
            }
        }
        // What is left has never been seen: it waits for the machine. Two readers can ask for the
        // same text at once; the second insert is refused by the unique key and that is fine.
        byHash.forEach(
                (hash, source) -> {
                    try {
                        newTx.executeWithoutResult(
                                tx ->
                                        repository.saveAndFlush(
                                                ContentTranslation.builder()
                                                        .locale(l)
                                                        .sourceHash(hash)
                                                        .sourceText(source)
                                                        .build()));
                    } catch (RuntimeException e) {
                        log.debug("Content translation already queued: {}", e.getMessage());
                    }
                });
        return out;
    }

    @Override
    public void localize(JsonNode body, String locale) {
        if (body == null || !supports(locale)) return;
        Map<String, List<Consumer<String>>> targets = new LinkedHashMap<>();
        collect(body, targets);
        if (targets.isEmpty()) return;
        Map<String, String> known = lookupAndQueue(locale, targets.keySet());
        known.forEach(
                (source, translated) ->
                        targets.getOrDefault(source, List.of())
                                .forEach(set -> set.accept(translated)));
    }

    private static void collect(JsonNode node, Map<String, List<Consumer<String>>> targets) {
        if (node instanceof ObjectNode object) {
            List<String> names = new ArrayList<>();
            object.fieldNames().forEachRemaining(names::add);
            for (String name : names) {
                JsonNode value = object.get(name);
                if (FIELDS.contains(name) && !hasOwnAmharic(object, name)) {
                    if (value.isTextual()) {
                        add(targets, value.asText(), t -> object.put(name, t));
                        continue;
                    }
                    if (value instanceof ArrayNode array) {
                        for (int i = 0; i < array.size(); i++) {
                            if (!array.get(i).isTextual()) continue;
                            int at = i;
                            add(targets, array.get(i).asText(), t -> array.set(at, t));
                        }
                    }
                }
                collect(value, targets);
            }
        } else if (node instanceof ArrayNode array) {
            array.forEach(item -> collect(item, targets));
        }
    }

    /**
     * A field whose Amharic the seller typed (descriptionAm, nameAm) is left to the reader's page.
     */
    private static boolean hasOwnAmharic(ObjectNode object, String name) {
        String base = name.endsWith("En") ? name.substring(0, name.length() - 2) : name;
        JsonNode am = object.get(base + "Am");
        return am != null && am.isTextual() && !am.asText().isBlank();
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
        List<String> translated = null;
        try {
            translated =
                    machine.translate(
                            batch.get(0).getLocale(),
                            batch.stream().map(ContentTranslation::getSourceText).toList());
        } catch (RuntimeException e) {
            log.warn("Machine translation failed for {} texts: {}", batch.size(), e.getMessage());
        }
        int done = 0;
        for (int i = 0; i < batch.size(); i++) {
            ContentTranslation row = batch.get(i);
            String t = translated != null && i < translated.size() ? translated.get(i) : null;
            boolean usable =
                    t != null
                            && !t.isBlank()
                            && t.length() <= MAX_TRANSLATION
                            && ETHIOPIC.matcher(t).find();
            row.setAttempts(row.getAttempts() + 1);
            if (usable) {
                row.setTranslatedText(t.trim());
                row.setStatus(Status.DONE);
                row.setOrigin(Origin.MACHINE);
                done++;
            } else if (row.getAttempts() >= MAX_ATTEMPTS) {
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

    private static String checked(String locale) {
        if (locale == null || !UiTranslationServiceImpl.LOCALES.contains(locale.trim()))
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
