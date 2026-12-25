package com.housingplatform.shared.repository;

import jakarta.persistence.Convert;
import jakarta.persistence.Lob;
import jakarta.persistence.Transient;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.hibernate.annotations.JdbcTypeCode;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

/**
 * What the website's one table asks of a list, answered for any entity: a search (`q`), a filter
 * for each field, a sort, a page. Nothing is listed here or in a service: the fields are read from
 * the entity, so a field added to it can be searched, filtered and sorted with no other change.
 *
 * <pre>
 *   Specification&lt;Thing&gt; spec = scope.and(TableQuery.where(Thing.class, params));
 *   Page&lt;Thing&gt; page = repository.findAll(spec, TableQuery.page(Thing.class, params, newestFirst));
 *   return TableQuery.describe(page.map(this::toResponse), Thing.class);
 * </pre>
 *
 * The request (see the website's {@code shared/api/pageQuery.js}): {@code page}, {@code size},
 * {@code sort=field,asc}, {@code q}, and a parameter per field: words for a text ({@code
 * name=merit}, contains), a constant for a choice ({@code status=APPROVED}), {@code true} or {@code
 * false}, and a range for a number or a date ({@code price=100..500}, {@code
 * createdAt=2026-12-01..2026-12-31}, either end may be left out). A parameter that names no field
 * is not this class's to answer and is passed over; a value that cannot be read is passed over too.
 */
public final class TableQuery {

    private TableQuery() {}

    /** A field as the table filters it. */
    public enum Kind {
        TEXT,
        CHOICE,
        BOOLEAN,
        NUMBER,
        DATE
    }

    private record Column(String name, Kind kind, Class<?> type) {}

    private static final Set<String> NOT_A_FIELD = Set.of("page", "size", "sort", "q", "search");
    private static final Pattern SECRET =
            Pattern.compile("pass(word)?|secret|token|hash|salt|otp", Pattern.CASE_INSENSITIVE);
    private static final int LARGEST_PAGE = 500;
    private static final Map<Class<?>, Map<String, Column>> KNOWN = new ConcurrentHashMap<>();

    /** The search and every field filter the request carries, as one condition. */
    public static <T> Specification<T> where(Class<T> type, Map<String, String> params) {
        return where(type, params, Set.of());
    }

    /**
     * As {@link #where(Class, Map)}, leaving out the parameters the caller answers itself (a status
     * it reads its own way, a scope).
     */
    public static <T> Specification<T> where(
            Class<T> type, Map<String, String> params, Set<String> answeredElsewhere) {
        Map<String, String> asked = params == null ? Map.of() : params;
        return search(type, firstOf(asked.get("q"), asked.get("search")))
                .and(filters(type, asked, answeredElsewhere));
    }

    /** Only the field filters: for a list that searches its own way. */
    public static <T> Specification<T> filters(
            Class<T> type, Map<String, String> params, Set<String> answeredElsewhere) {
        Map<String, String> asked = params == null ? Map.of() : params;
        Specification<T> spec = Specification.where(null);
        Map<String, Column> columns = columns(type);
        for (Map.Entry<String, String> e : asked.entrySet()) {
            Column column = columns.get(e.getKey());
            String value = e.getValue() == null ? "" : e.getValue().trim();
            if (column == null
                    || value.isEmpty()
                    || NOT_A_FIELD.contains(e.getKey())
                    || answeredElsewhere.contains(e.getKey())) {
                continue;
            }
            spec = spec.and((root, query, cb) -> filter(column, value, root, cb));
        }
        return spec;
    }

    /** Rows where any text field holds the words, or a choice is named by them. */
    public static <T> Specification<T> search(Class<T> type, String words) {
        if (words == null || words.isBlank()) {
            return Specification.where(null);
        }
        String asked = words.trim();
        return (root, query, cb) -> {
            List<Predicate> any = new ArrayList<>();
            for (Column column : columns(type).values()) {
                if (column.kind() == Kind.TEXT) {
                    any.add(contains(cb, root.get(column.name()), asked));
                } else if (column.kind() == Kind.CHOICE) {
                    List<Object> named = constantsNamed(column.type(), asked, false);
                    if (!named.isEmpty()) {
                        any.add(root.get(column.name()).in(named));
                    }
                }
            }
            return any.isEmpty() ? cb.disjunction() : cb.or(any.toArray(Predicate[]::new));
        };
    }

    /**
     * The page asked for, sorted by a field of the entity. A sort that names no field (a column the
     * screen composed) falls back to the usual order instead of failing the request.
     */
    public static Pageable page(Class<?> type, Map<String, String> params, Sort usual) {
        Map<String, String> asked = params == null ? Map.of() : params;
        int page = Math.max(0, number(asked.get("page"), 0));
        int size = Math.min(LARGEST_PAGE, Math.max(1, number(asked.get("size"), 20)));
        return PageRequest.of(page, size, sort(type, asked.get("sort"), usual));
    }

    /** As {@link #page(Class, Map, Sort)} for a handler that already holds a {@link Pageable}. */
    public static Pageable page(Class<?> type, Pageable asked, Sort usual) {
        Map<String, Column> columns = columns(type);
        List<Sort.Order> known =
                asked.getSort().stream().filter(o -> columns.containsKey(o.getProperty())).toList();
        return PageRequest.of(
                asked.getPageNumber(),
                Math.min(LARGEST_PAGE, asked.getPageSize()),
                known.isEmpty() ? usual : Sort.by(known));
    }

    private static Sort sort(Class<?> type, String asked, Sort usual) {
        if (asked == null || asked.isBlank()) {
            return usual;
        }
        String[] parts = asked.split(",");
        String field = parts[0].trim();
        if (!columns(type).containsKey(field)) {
            return usual;
        }
        boolean down = parts.length > 1 && parts[1].trim().equalsIgnoreCase("desc");
        return Sort.by(down ? Sort.Direction.DESC : Sort.Direction.ASC, field);
    }

    /**
     * The page with what the table may filter and sort by, so the website offers exactly that: the
     * answer carries {@code tableFields}, each field with its kind and, for a choice, its values.
     */
    public static <R> TablePage<R> describe(Page<R> page, Class<?> type) {
        Map<String, Object> fields = new LinkedHashMap<>();
        for (Column column : columns(type).values()) {
            if (column.kind() == Kind.CHOICE) {
                fields.put(
                        column.name(),
                        Arrays.stream(column.type().getEnumConstants())
                                .map(c -> ((Enum<?>) c).name())
                                .toList());
            } else {
                fields.put(column.name(), column.kind().name().toLowerCase(Locale.ROOT));
            }
        }
        return new TablePage<>(page, fields);
    }

    /** The names of the fields a table may filter and sort this entity by. */
    public static Set<String> fields(Class<?> type) {
        return columns(type).keySet();
    }

    // ---- one field's filter ----

    private static Predicate filter(Column column, String value, Root<?> root, CriteriaBuilder cb) {
        switch (column.kind()) {
            case TEXT:
                return contains(cb, root.get(column.name()), value);
            case CHOICE:
                List<Object> exact = constantsNamed(column.type(), value, true);
                List<Object> named =
                        exact.isEmpty() ? constantsNamed(column.type(), value, false) : exact;
                return named.isEmpty() ? cb.disjunction() : root.get(column.name()).in(named);
            case BOOLEAN:
                if (!value.equalsIgnoreCase("true") && !value.equalsIgnoreCase("false")) {
                    return cb.conjunction();
                }
                return cb.equal(root.get(column.name()), Boolean.parseBoolean(value));
            case NUMBER:
                return numbers(column, value, root, cb);
            default:
                return days(column, value, root, cb);
        }
    }

    private static Predicate contains(CriteriaBuilder cb, Expression<String> field, String words) {
        String like =
                "%"
                        + words.toLowerCase(Locale.ROOT)
                                .replace("\\", "\\\\")
                                .replace("%", "\\%")
                                .replace("_", "\\_")
                        + "%";
        return cb.like(cb.lower(field), like, '\\');
    }

    private static List<Object> constantsNamed(Class<?> type, String words, boolean exactly) {
        String asked = words.trim().toUpperCase(Locale.ROOT).replaceAll("[\\s-]+", "_");
        List<Object> out = new ArrayList<>();
        for (Object constant : type.getEnumConstants()) {
            String name = ((Enum<?>) constant).name().toUpperCase(Locale.ROOT);
            if (exactly ? name.equals(asked) : name.contains(asked)) {
                out.add(constant);
            }
        }
        return out;
    }

    private static String[] range(String value) {
        int at = value.indexOf("..");
        if (at < 0) {
            return new String[] {value, value};
        }
        return new String[] {value.substring(0, at).trim(), value.substring(at + 2).trim()};
    }

    private static Predicate numbers(
            Column column, String value, Root<?> root, CriteriaBuilder cb) {
        String[] ends = range(value);
        try {
            Expression<BigDecimal> field = cb.toBigDecimal(root.<Number>get(column.name()));
            Predicate out = cb.conjunction();
            if (!ends[0].isEmpty()) {
                out = cb.and(out, cb.greaterThanOrEqualTo(field, new BigDecimal(ends[0])));
            }
            if (!ends[1].isEmpty()) {
                out = cb.and(out, cb.lessThanOrEqualTo(field, new BigDecimal(ends[1])));
            }
            return out;
        } catch (NumberFormatException notANumber) {
            return cb.conjunction();
        }
    }

    /** Whole days, both ends included. Stored times are UTC (see {@code PlatformTime}). */
    private static Predicate days(Column column, String value, Root<?> root, CriteriaBuilder cb) {
        String[] ends = range(value);
        try {
            LocalDate from = ends[0].isEmpty() ? null : LocalDate.parse(ends[0].substring(0, 10));
            LocalDate to = ends[1].isEmpty() ? null : LocalDate.parse(ends[1].substring(0, 10));
            Predicate out = cb.conjunction();
            if (column.type() == LocalDate.class) {
                Expression<LocalDate> field = root.get(column.name());
                if (from != null) out = cb.and(out, cb.greaterThanOrEqualTo(field, from));
                if (to != null) out = cb.and(out, cb.lessThanOrEqualTo(field, to));
            } else if (column.type() == Instant.class) {
                Expression<Instant> field = root.get(column.name());
                if (from != null) {
                    Instant start = from.atStartOfDay().toInstant(ZoneOffset.UTC);
                    out = cb.and(out, cb.greaterThanOrEqualTo(field, start));
                }
                if (to != null) {
                    Instant end = to.plusDays(1).atStartOfDay().toInstant(ZoneOffset.UTC);
                    out = cb.and(out, cb.lessThan(field, end));
                }
            } else {
                Expression<LocalDateTime> field = root.get(column.name());
                if (from != null) {
                    out = cb.and(out, cb.greaterThanOrEqualTo(field, from.atStartOfDay()));
                }
                if (to != null) {
                    out = cb.and(out, cb.lessThan(field, to.plusDays(1).atStartOfDay()));
                }
            }
            return out;
        } catch (RuntimeException notADay) {
            return cb.conjunction();
        }
    }

    // ---- reading the entity ----

    private static Map<String, Column> columns(Class<?> type) {
        return KNOWN.computeIfAbsent(type, TableQuery::read);
    }

    private static Map<String, Column> read(Class<?> type) {
        List<Class<?>> line = new ArrayList<>();
        for (Class<?> c = type; c != null && c != Object.class; c = c.getSuperclass()) {
            line.add(0, c);
        }
        Map<String, Column> out = new LinkedHashMap<>();
        for (Class<?> c : line) {
            for (Field field : c.getDeclaredFields()) {
                Kind kind = kindOf(field);
                if (kind != null) {
                    out.put(field.getName(), new Column(field.getName(), kind, field.getType()));
                }
            }
        }
        return out;
    }

    private static Kind kindOf(Field field) {
        int modifiers = field.getModifiers();
        if (Modifier.isStatic(modifiers)
                || Modifier.isTransient(modifiers)
                || field.isAnnotationPresent(Transient.class)
                || field.isAnnotationPresent(Convert.class)
                || field.isAnnotationPresent(Lob.class)
                || field.isAnnotationPresent(JdbcTypeCode.class)
                || SECRET.matcher(field.getName()).find()) {
            return null;
        }
        Class<?> type = field.getType();
        if (type == String.class) {
            jakarta.persistence.Column column =
                    field.getAnnotation(jakarta.persistence.Column.class);
            // A JSON column is not words to search.
            boolean json =
                    column != null
                            && column.columnDefinition().toLowerCase(Locale.ROOT).contains("json");
            return json ? null : Kind.TEXT;
        }
        if (type.isEnum()) return Kind.CHOICE;
        if (type == Boolean.class || type == boolean.class) return Kind.BOOLEAN;
        if (Number.class.isAssignableFrom(type)
                || type == int.class
                || type == long.class
                || type == double.class
                || type == float.class) {
            return Kind.NUMBER;
        }
        if (type == LocalDate.class || type == LocalDateTime.class || type == Instant.class) {
            return Kind.DATE;
        }
        return null;
    }

    private static String firstOf(String a, String b) {
        return a != null && !a.isBlank() ? a : b;
    }

    private static int number(String value, int otherwise) {
        try {
            return value == null || value.isBlank() ? otherwise : Integer.parseInt(value.trim());
        } catch (NumberFormatException notANumber) {
            return otherwise;
        }
    }
}
