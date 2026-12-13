package com.housingplatform.admin.service.impl;

import com.housingplatform.admin.dto.OrganizationPurgeDtos.Affected;
import com.housingplatform.admin.dto.OrganizationPurgeDtos.OrgRow;
import com.housingplatform.admin.dto.OrganizationPurgeDtos.Preview;
import com.housingplatform.admin.dto.OrganizationPurgeDtos.Result;
import com.housingplatform.admin.service.OrganizationPurgeService;
import com.housingplatform.identity.domain.Organization;
import com.housingplatform.identity.repository.OrganizationRepository;
import com.housingplatform.shared.exception.BusinessException;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.sql.DataSource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** See {@link OrganizationPurgeService}. */
@Service
@RequiredArgsConstructor
@Slf4j
public class OrganizationPurgeServiceImpl implements OrganizationPurgeService {

    /** The organizer runs the platform: deleting it would break the expo itself. */
    static final String ORGANIZER = "Dream Teams Trading PLC";

    private static final int CHUNK = 400;

    private static final List<String> PRIVILEGED = List.of("ADMIN", "SUPER_ADMIN");

    /**
     * Booths belong to the floor plan: one a deleted reservation held is released, never deleted.
     */
    private static final String BOOTH_TABLE = "booth";

    /** Shared tables no organization owns: reaching one means the plan is wrong, so it stops. */
    private static final Set<String> NEVER =
            Set.of("booth", "users", "organizations", "market_categories", "sponsorships");

    private static final List<Fk> SOFT_USER_LINKS =
            List.of(
                    new Fk("quote_requests", "buyer_user_id"),
                    new Fk("product_orders", "buyer_user_id"));

    @jakarta.persistence.PersistenceContext private jakarta.persistence.EntityManager em;

    private final OrganizationRepository organizations;
    private final JdbcTemplate jdbc;
    private final DataSource dataSource;
    private final com.housingplatform.reservation.service.BoothService boothService;
    private final org.springframework.cache.CacheManager caches;

    // ---------------------------------------------------------------- the schema, from its keys

    /**
     * A foreign key into {@code parent}: rows of {@code table} whose {@code column} points at it.
     */
    private record Fk(String table, String column) {}

    private record Schema(
            Map<String, String> tables, // lower-case name -> real name
            Map<String, List<Fk>> children, // lower-case parent -> keys pointing at it
            Map<String, String> primaryKey, // lower-case table -> single pk column (real name)
            Set<String> nullable) // lower-case "table.column" that may be NULL
    {}

    private Schema schema() {
        try (Connection c = dataSource.getConnection()) {
            DatabaseMetaData md = c.getMetaData();
            String catalog = c.getCatalog();
            String schemaName = c.getSchema();
            Map<String, String> tables = new HashMap<>();
            try (ResultSet rs = md.getTables(catalog, schemaName, "%", new String[] {"TABLE"})) {
                while (rs.next()) {
                    String t = rs.getString("TABLE_NAME");
                    tables.put(t.toLowerCase(Locale.ROOT), t);
                }
            }
            Map<String, List<Fk>> children = new HashMap<>();
            Map<String, String> pks = new HashMap<>();
            Set<String> nullable = new HashSet<>();
            for (String real : tables.values()) {
                try (ResultSet rs = md.getColumns(catalog, schemaName, real, "%")) {
                    while (rs.next()) {
                        if (rs.getInt("NULLABLE") == DatabaseMetaData.columnNullable) {
                            nullable.add(
                                    (real + "." + rs.getString("COLUMN_NAME"))
                                            .toLowerCase(Locale.ROOT));
                        }
                    }
                }
                try (ResultSet rs = md.getPrimaryKeys(catalog, schemaName, real)) {
                    List<String> cols = new ArrayList<>();
                    while (rs.next()) cols.add(rs.getString("COLUMN_NAME"));
                    if (cols.size() == 1) pks.put(real.toLowerCase(Locale.ROOT), cols.get(0));
                }
                try (ResultSet rs = md.getImportedKeys(catalog, schemaName, real)) {
                    while (rs.next()) {
                        String parent = rs.getString("PKTABLE_NAME").toLowerCase(Locale.ROOT);
                        children.computeIfAbsent(parent, k -> new ArrayList<>())
                                .add(new Fk(real, rs.getString("FKCOLUMN_NAME")));
                    }
                }
            }
            // Links kept as plain ids, with no key in the database: what a user bought or asked
            // for.
            for (Fk soft : SOFT_USER_LINKS) {
                String real = tables.get(soft.table());
                if (real != null) {
                    children.computeIfAbsent("users", k -> new ArrayList<>())
                            .add(new Fk(real, soft.column()));
                }
            }
            return new Schema(tables, children, pks, nullable);
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException("Could not read the database schema", e);
        }
    }

    // ---------------------------------------------------------------- the plan

    /** One thing to do, children before parents. */
    private record Step(String table, String column, String action, List<Object> ids) {}

    private final class Planner {
        final Schema s = schema();
        final List<Step> steps = new ArrayList<>();
        final Map<String, Set<Object>> seen = new HashMap<>();
        final Set<String> problems = new java.util.LinkedHashSet<>();

        void collect(String table, List<Object> ids) {
            String key = table.toLowerCase(Locale.ROOT);
            for (Fk fk : s.children().getOrDefault(key, List.of())) {
                String ck = fk.table().toLowerCase(Locale.ROOT);
                String col = ck + "." + fk.column().toLowerCase(Locale.ROOT);
                if (key.equals("organizations") && col.equals("users.organization_id")) {
                    // The organization's accounts go with it; an administrator's account is only
                    // detached, so nobody can delete the people who run the platform.
                    List<Object> members = select(fk.table(), "id", fk.column(), ids);
                    List<Object> admins = members.isEmpty() ? List.of() : privileged(members);
                    List<Object> doomed =
                            members.stream().filter(m -> !admins.contains(m)).toList();
                    if (!admins.isEmpty())
                        steps.add(new Step(fk.table(), "id", "detach-user", admins));
                    Set<Object> done = seen.computeIfAbsent(ck, k -> new HashSet<>());
                    List<Object> fresh = doomed.stream().filter(done::add).toList();
                    if (!fresh.isEmpty()) {
                        collect(fk.table(), fresh);
                        steps.add(new Step(fk.table(), "id", "delete", fresh));
                    }
                    continue;
                }
                if (key.equals("users") && s.nullable().contains(col)) {
                    // Something a deleted user merely touched (assigned to, primary contact of):
                    // the row stays and forgets the user.
                    steps.add(new Step(fk.table(), fk.column(), "detach", ids));
                    continue;
                }
                if (ck.equals(BOOTH_TABLE) && fk.column().equalsIgnoreCase("reservation_id")) {
                    steps.add(new Step(fk.table(), fk.column(), "release", ids));
                    continue;
                }
                String pk = s.primaryKey().get(ck);
                List<Object> childIds =
                        select(fk.table(), pk == null ? fk.column() : pk, fk.column(), ids);
                if (childIds.isEmpty()) continue;
                if (NEVER.contains(ck)) {
                    problems.add(
                            ck
                                    + " ("
                                    + childIds.size()
                                    + " rows linked through "
                                    + fk.column()
                                    + ")");
                    continue;
                }
                if (pk == null) {
                    // A link table with no key of its own and nothing hanging off it.
                    steps.add(new Step(fk.table(), fk.column(), "delete", ids));
                    continue;
                }
                Set<Object> done = seen.computeIfAbsent(ck, k -> new HashSet<>());
                List<Object> fresh = childIds.stream().filter(done::add).toList();
                if (fresh.isEmpty()) continue;
                collect(fk.table(), fresh);
                steps.add(new Step(fk.table(), pk, "delete", fresh));
            }
        }

        private List<Object> privileged(List<Object> userIds) {
            String real = s.tables().get("user_roles");
            if (real == null) return List.of();
            List<Object> out = new ArrayList<>();
            for (List<Object> part : chunks(userIds)) {
                List<Object> args = new ArrayList<>(part);
                args.addAll(PRIVILEGED);
                out.addAll(
                        jdbc.queryForList(
                                "SELECT DISTINCT user_id FROM "
                                        + real
                                        + " WHERE user_id IN ("
                                        + marks(part)
                                        + ") AND role IN ("
                                        + marks(PRIVILEGED)
                                        + ")",
                                Object.class,
                                args.toArray()));
            }
            return out;
        }

        private List<Object> select(String table, String select, String where, List<Object> ids) {
            List<Object> out = new ArrayList<>();
            for (List<Object> part : chunks(ids)) {
                out.addAll(
                        jdbc.queryForList(
                                "SELECT "
                                        + select
                                        + " FROM "
                                        + table
                                        + " WHERE "
                                        + where
                                        + " IN ("
                                        + marks(part)
                                        + ")",
                                Object.class,
                                part.toArray()));
            }
            return out;
        }
    }

    private static List<List<Object>> chunks(List<Object> ids) {
        List<List<Object>> out = new ArrayList<>();
        for (int i = 0; i < ids.size(); i += CHUNK) {
            out.add(ids.subList(i, Math.min(ids.size(), i + CHUNK)));
        }
        return out;
    }

    private static String marks(List<?> part) {
        return String.join(",", java.util.Collections.nCopies(part.size(), "?"));
    }

    private Planner plan(Organization org) {
        Planner p = new Planner();
        p.collect("organizations", List.of(org.getId()));
        return p;
    }

    private static List<Affected> summary(List<Step> steps) {
        Map<String, Integer> rows = new LinkedHashMap<>();
        for (Step st : steps) {
            if (!st.action().equals("delete")) continue;
            rows.merge(
                    st.table().toLowerCase(Locale.ROOT) + "|delete", st.ids().size(), Integer::sum);
        }
        List<Affected> out = new ArrayList<>();
        rows.forEach((k, v) -> out.add(new Affected(k.split("\\|")[0], "delete", v)));
        return out;
    }

    // ---------------------------------------------------------------- the service

    @Override
    @Transactional(readOnly = true)
    public List<OrgRow> list(String q) {
        String needle = q == null ? "" : q.trim().toLowerCase(Locale.ROOT);
        return organizations.findAll().stream()
                .filter(
                        o ->
                                needle.isEmpty()
                                        || o.getName().toLowerCase(Locale.ROOT).contains(needle)
                                        || (o.getRegistrationNumber() != null
                                                && o.getRegistrationNumber()
                                                        .toLowerCase(Locale.ROOT)
                                                        .contains(needle)))
                .sorted(
                        (a, b) ->
                                String.valueOf(b.getCreatedAt())
                                        .compareTo(String.valueOf(a.getCreatedAt())))
                .limit(300)
                .map(
                        o ->
                                new OrgRow(
                                        o.getId(),
                                        o.getName(),
                                        o.getType() == null ? null : o.getType().name(),
                                        o.getStatus() == null ? null : o.getStatus().name(),
                                        o.isSample(),
                                        o.getRegistrationNumber(),
                                        source(o),
                                        o.getCreatedAt() == null
                                                ? null
                                                : o.getCreatedAt().toString()))
                .toList();
    }

    private static String source(Organization o) {
        String r = o.getRegistrationNumber();
        if (r == null) return "registered";
        if (r.startsWith("SAMPLE-MKT-")) return "sample";
        if (r.startsWith("CONFIRMED-")) return "confirmed";
        return o.isSample() ? "sample" : "registered";
    }

    private Organization load(UUID id) {
        return organizations
                .findById(id)
                .orElseThrow(() -> new BusinessException("Organization not found"));
    }

    private static String blocked(Organization o, Planner p) {
        if (ORGANIZER.equalsIgnoreCase(o.getName().trim())) {
            return "This is the organizer of the expo; it cannot be deleted here.";
        }
        return p.problems.isEmpty()
                ? null
                : "Shared records are linked to it and would be lost: "
                        + String.join(", ", p.problems);
    }

    @Override
    @Transactional(readOnly = true)
    public Preview preview(UUID organizationId) {
        Organization o = load(organizationId);
        Planner p = plan(o);
        String why = blocked(o, p);
        List<Affected> affected = summary(p.steps);
        int total = affected.stream().mapToInt(Affected::rows).sum() + 1;
        return new Preview(
                o.getId(),
                o.getName(),
                o.getStatus() == null ? null : o.getStatus().name(),
                o.isSample(),
                why != null,
                why,
                total,
                affected);
    }

    @Override
    @Transactional
    public Result purge(UUID organizationId, String confirmName) {
        Organization o = load(organizationId);
        em.flush();
        Planner p = plan(o);
        String why = blocked(o, p);
        if (why != null) throw new BusinessException(why);
        if (confirmName == null || !confirmName.trim().equals(o.getName().trim())) {
            throw new BusinessException("Type the organization's exact name to confirm");
        }
        int deleted = 0, unlinked = 0;
        for (Step st : p.steps) {
            for (List<Object> part : chunks(st.ids())) {
                Object[] args = part.toArray();
                String in = " IN (" + marks(part) + ")";
                switch (st.action()) {
                    case "detach-user" -> unlinked +=
                            jdbc.update(
                                    "UPDATE "
                                            + st.table()
                                            + " SET organization_id = NULL WHERE id"
                                            + in,
                                    args);
                    case "detach" -> unlinked +=
                            jdbc.update(
                                    "UPDATE "
                                            + st.table()
                                            + " SET "
                                            + st.column()
                                            + " = NULL WHERE "
                                            + st.column()
                                            + in,
                                    args);
                    case "release" -> {
                        // The floor plan's own release, as the reservations page uses it.
                        for (Object reservationId : part) {
                            UUID rid =
                                    reservationId instanceof UUID u
                                            ? u
                                            : UUID.fromString(reservationId.toString());
                            unlinked += boothService.codesFor(rid).size();
                            boothService.release(rid);
                        }
                        em.flush();
                    }
                    default -> deleted +=
                            jdbc.update(
                                    "DELETE FROM " + st.table() + " WHERE " + st.column() + in,
                                    args);
                }
            }
        }
        deleted += jdbc.update("DELETE FROM organizations WHERE id = ?", o.getId());
        // The rows went through SQL: nothing loaded earlier in this session may be trusted now.
        em.clear();
        // Lists the site keeps in memory (listings, directory) must not show what is gone.
        caches.getCacheNames()
                .forEach(
                        n ->
                                java.util.Optional.ofNullable(caches.getCache(n))
                                        .ifPresent(org.springframework.cache.Cache::clear));
        log.warn(
                "Organization {} ({}) deleted with everything linked to it: {} rows deleted, {} detached or released",
                o.getName(),
                o.getId(),
                deleted,
                unlinked);
        return new Result(o.getName(), deleted, unlinked, summary(p.steps));
    }
}
