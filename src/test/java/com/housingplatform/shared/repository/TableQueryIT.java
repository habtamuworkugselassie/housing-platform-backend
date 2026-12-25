package com.housingplatform.shared.repository;

import static org.assertj.core.api.Assertions.assertThat;

import com.housingplatform.BaseIntegrationTest;
import com.housingplatform.exhibition.domain.ExhibitionVideoFeedback;
import com.housingplatform.exhibition.domain.ExhibitionVideoFeedback.FeedbackStatus;
import com.housingplatform.exhibition.domain.ExhibitionVideoFeedback.SubmitterRole;
import com.housingplatform.exhibition.repository.ExhibitionVideoFeedbackRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.metamodel.EntityType;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

/**
 * The website's table asks any list for a search, a filter per field and a sort. These run against
 * the database, so a field that cannot be searched or sorted there (a kind the database does not
 * compare as the entity says) fails here and not on a screen.
 */
class TableQueryIT extends BaseIntegrationTest {

    @PersistenceContext private EntityManager em;
    @Autowired private ExhibitionVideoFeedbackRepository feedback;

    private static final Sort NEWEST = Sort.by(Sort.Direction.DESC, "createdAt");

    @Test
    void everyFieldOfEveryEntityCanBeSearchedFilteredAndSorted() {
        List<String> failed = new ArrayList<>();
        for (EntityType<?> entity : em.getMetamodel().getEntities()) {
            Class<?> type = entity.getJavaType();
            try {
                Page<?> described = TableQuery.describe(Page.empty(), type);
                @SuppressWarnings("unchecked")
                Map<String, Object> fields = ((TablePage<?>) described).getTableFields();
                Map<String, String> params = new LinkedHashMap<>();
                params.put("q", "merit 50%_x");
                for (Map.Entry<String, Object> field : fields.entrySet()) {
                    Object kind = field.getValue();
                    params.put(
                            field.getKey(),
                            kind instanceof List<?> choices
                                    ? String.valueOf(choices.isEmpty() ? "x" : choices.get(0))
                                    : switch (String.valueOf(kind)) {
                                        case "number" -> "1..100";
                                        case "date" -> "2026-12-01..2026-12-31";
                                        case "boolean" -> "true";
                                        default -> "abc";
                                    });
                }
                count(type, params, null);
                for (String field : fields.keySet()) {
                    count(type, Map.of(), field);
                }
            } catch (RuntimeException e) {
                failed.add(type.getSimpleName() + ": " + e.getMessage());
            }
        }
        assertThat(failed).isEmpty();
    }

    private <T> void count(Class<T> type, Map<String, String> params, String sortBy) {
        CriteriaBuilder cb = em.getCriteriaBuilder();
        CriteriaQuery<T> query = cb.createQuery(type);
        Root<T> root = query.from(type);
        Specification<T> spec = TableQuery.where(type, params);
        jakarta.persistence.criteria.Predicate where = spec.toPredicate(root, query, cb);
        if (where != null) {
            query.where(where);
        }
        if (sortBy != null) {
            query.orderBy(cb.asc(root.get(sortBy)));
        }
        em.createQuery(query.select(root)).setMaxResults(1).getResultList();
    }

    @Test
    void searchesFiltersSortsAndPagesTheWholeList() {
        feedback.deleteAll();
        for (int i = 0; i < 30; i++) {
            ExhibitionVideoFeedback row = new ExhibitionVideoFeedback();
            row.setSubmitterName(i % 2 == 0 ? "Meron " + i : "Sara " + i);
            row.setSubmitterEmail(String.format("p%02d@example.com", i));
            row.setSubmitterRole(i < 10 ? SubmitterRole.EXHIBITOR : SubmitterRole.VISITOR);
            row.setCompanyName(i == 7 ? "50%_off Traders" : "Merit Properties");
            row.setVideoUrl("/v/" + i + ".mp4");
            row.setStatus(i % 3 == 0 ? FeedbackStatus.PENDING : FeedbackStatus.APPROVED);
            feedback.save(row);
        }
        feedback.flush();

        // A search reads every text field, and a choice by its name; a wildcard typed is a letter.
        assertThat(total(Map.of("q", "meron"))).isEqualTo(15);
        assertThat(total(Map.of("q", "50%_off"))).isEqualTo(1);
        assertThat(total(Map.of("q", "pend"))).isEqualTo(10);
        // Filters narrow together, with the search.
        assertThat(total(Map.of("status", "PENDING"))).isEqualTo(10);
        assertThat(total(Map.of("status", "pending", "submitterRole", "EXHIBITOR"))).isEqualTo(4);
        assertThat(total(Map.of("submitterName", "sara", "status", "APPROVED", "q", "merit")))
                .isEqualTo(9);
        String today = LocalDate.now(java.time.ZoneOffset.UTC).toString();
        assertThat(total(Map.of("createdAt", today.substring(0, 4) + "-01-01.."))).isEqualTo(30);
        assertThat(total(Map.of("createdAt", "..2000-01-01"))).isZero();
        // A parameter that names no field, and a value that cannot be read, are passed over.
        assertThat(total(Map.of("tab", "all", "createdAt", "soon"))).isEqualTo(30);

        // Sorted and paged by the database; a sort that names no field keeps the usual order.
        Page<ExhibitionVideoFeedback> second =
                feedback.findAll(
                        TableQuery.where(ExhibitionVideoFeedback.class, Map.of()),
                        TableQuery.page(
                                ExhibitionVideoFeedback.class,
                                Map.of("page", "1", "size", "10", "sort", "submitterEmail,asc"),
                                NEWEST));
        assertThat(second.getTotalElements()).isEqualTo(30);
        assertThat(second.getContent().get(0).getSubmitterEmail()).isEqualTo("p10@example.com");
        assertThat(
                        TableQuery.page(
                                        ExhibitionVideoFeedback.class,
                                        Map.of("sort", "nothing,asc", "size", "100000"),
                                        NEWEST)
                                .getSort())
                .isEqualTo(NEWEST);

        // The page says what the list can be filtered by: a choice with its values, never a secret.
        Map<String, Object> fields =
                ((TablePage<?>) TableQuery.describe(second, ExhibitionVideoFeedback.class))
                        .getTableFields();
        assertThat(fields.get("status")).isEqualTo(List.of("PENDING", "APPROVED", "REJECTED"));
        assertThat(fields.get("submitterName")).isEqualTo("text");
        assertThat(fields.get("createdAt")).isEqualTo("date");
        assertThat(TableQuery.fields(com.housingplatform.identity.domain.User.class))
                .noneMatch(name -> name.toLowerCase().contains("password"));
    }

    private long total(Map<String, String> params) {
        return feedback.count(TableQuery.where(ExhibitionVideoFeedback.class, params));
    }
}
