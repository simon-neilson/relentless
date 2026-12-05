package app.relentless.sharing;

import jakarta.persistence.EntityManager;
import jakarta.persistence.Query;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

/**
 * The sharing tables, read and written in the caller's transaction, which is bound to whoever's
 * row-level security applies (SPEC §8.4). Codes are kept as a hash to find them, and encrypted
 * with the manager's key to show them again.
 */
@Component
class SharingStore {

    /** Upper-case letters and digits without look-alikes (0/O, 1/I/L, U/V), as invites use. */
    private static final String ALPHABET = "ABCDEFGHJKMNPQRSTWXYZ23456789";

    private static final int GROUPS = 3;
    private static final int GROUP_LENGTH = 4;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final EntityManager entityManager;

    SharingStore(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    /** A share's row. */
    record ShareRow(
            UUID id,
            UUID personId,
            UUID managerId,
            List<UUID> categories,
            boolean body,
            Instant startedAt,
            @Nullable Instant endedAt,
            @Nullable Instant lastViewedAt) {

        boolean live() {
            return endedAt == null;
        }
    }

    /** A live code, found by its hash, for someone who isn't its manager. */
    record FoundCode(
            UUID id,
            UUID managerId,
            String displayName,
            String title,
            List<String> askCategories,
            boolean askBody,
            int signups,
            int allowance) {}

    /** A manager's own row. */
    record ManagerRow(UUID userId, String displayName, String title, boolean managerOnly) {}

    /** A manager's live code. */
    record CodeRow(UUID id, String sealedCode, List<String> askCategories, boolean askBody) {}

    /** Twelve characters in groups of four, such as {@code 7KQ2-M9XD-4TPA}: about 58 bits (FR-SHR-02). */
    static String newCode() {
        StringBuilder code = new StringBuilder();
        for (int group = 0; group < GROUPS; group++) {
            if (group > 0) {
                code.append('-');
            }
            for (int i = 0; i < GROUP_LENGTH; i++) {
                code.append(ALPHABET.charAt(RANDOM.nextInt(ALPHABET.length())));
            }
        }
        return code.toString();
    }

    static String normalize(String code) {
        return code == null ? "" : code.toUpperCase(Locale.ROOT).replaceAll("[^A-Z0-9]", "");
    }

    static byte[] hash(String code) {
        try {
            return MessageDigest.getInstance("SHA-256")
                    .digest(("manager-code:" + normalize(code)).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is always available", e);
        }
    }

    // ---- Managers -------------------------------------------------------------------------------

    boolean isManager(UUID userId) {
        return Boolean.TRUE.equals(single(query("select exists (select 1 from {h-schema}manager where user_id = :user)")
                .setParameter("user", userId)));
    }

    Optional<ManagerRow> manager(UUID userId) {
        List<?> rows = query(
                        "select user_id, display_name, title, manager_only from {h-schema}manager where user_id = :user")
                .setParameter("user", userId)
                .getResultList();
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        Object[] r = (Object[]) rows.getFirst();
        return Optional.of(new ManagerRow((UUID) r[0], (String) r[1], (String) r[2], (Boolean) r[3]));
    }

    /** Whether the manager uses Relentless only for the people they look after (FR-SHR-01). */
    void setManagerOnly(UUID userId, boolean managerOnly) {
        query("update {h-schema}manager set manager_only = :only, updated_at = now() where user_id = :user")
                .setParameter("only", managerOnly)
                .setParameter("user", userId)
                .executeUpdate();
    }

    void updateManager(UUID userId, String displayName, String title) {
        query("""
                        update {h-schema}manager set display_name = :name, title = :title, updated_at = now()
                        where user_id = :user
                        """)
                .setParameter("name", displayName)
                .setParameter("title", title)
                .setParameter("user", userId)
                .executeUpdate();
    }

    /** Makes the new account a manager if its invite was a manager invite. Bound to the new account. */
    void managerFromInvite(UUID userId, @Nullable String name) {
        single(query("select {h-schema}manager_from_invite(:user, :name)")
                .setParameter("user", userId)
                .setParameter("name", name == null ? "" : name));
    }

    // ---- Codes ----------------------------------------------------------------------------------

    Optional<CodeRow> liveCode(UUID managerId) {
        List<?> rows = query("""
                        select id, code_sealed, array_to_string(ask_categories, ','), ask_body
                        from {h-schema}manager_code
                        where manager_id = :manager and voided_at is null
                        """).setParameter("manager", managerId).getResultList();
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        Object[] r = (Object[]) rows.getFirst();
        return Optional.of(new CodeRow((UUID) r[0], (String) r[1], split((String) r[2]), (Boolean) r[3]));
    }

    void voidCodes(UUID managerId) {
        query("""
                        update {h-schema}manager_code set voided_at = now(), updated_at = now()
                        where manager_id = :manager and voided_at is null
                        """).setParameter("manager", managerId).executeUpdate();
    }

    void insertCode(UUID id, UUID managerId, String code, String sealedCode, List<String> ask, boolean body) {
        query("""
                        insert into {h-schema}manager_code
                            (id, manager_id, code_hash, code_sealed, ask_categories, ask_body)
                        values (:id, :manager, :hash, :sealed, string_to_array(:ask, ','), :body)
                        """)
                .setParameter("id", id)
                .setParameter("manager", managerId)
                .setParameter("hash", hash(code))
                .setParameter("sealed", sealedCode)
                .setParameter("ask", String.join(",", ask))
                .setParameter("body", body)
                .executeUpdate();
    }

    Optional<FoundCode> findCode(String code) {
        if (normalize(code).length() != GROUPS * GROUP_LENGTH) {
            return Optional.empty();
        }
        List<?> rows = query("""
                        select code_id, manager_id, display_name, title, array_to_string(ask_categories, ','),
                               ask_body, signups, signup_allowance
                        from {h-schema}manager_code_find(:hash)
                        """).setParameter("hash", hash(code)).getResultList();
        if (rows.isEmpty()) {
            return Optional.empty();
        }
        Object[] r = (Object[]) rows.getFirst();
        return Optional.of(new FoundCode(
                (UUID) r[0],
                (UUID) r[1],
                (String) r[2],
                (String) r[3],
                split((String) r[4]),
                (Boolean) r[5],
                ((Number) r[6]).intValue(),
                ((Number) r[7]).intValue()));
    }

    /** Lets a new account in with a code; bound to the new account. */
    boolean signup(String code, UUID userId) {
        return single(query("select {h-schema}manager_code_signup(:hash, :user)")
                        .setParameter("hash", hash(code))
                        .setParameter("user", userId))
                != null;
    }

    long referralCount() {
        return ((Number) single(query("select {h-schema}sharing_referral_count()"))).longValue();
    }

    // ---- Shares ---------------------------------------------------------------------------------

    private static final String SHARE_COLUMNS = """
            select id, person_id, manager_id, array_to_string(categories, ','), body, started_at, ended_at,
                   last_viewed_at
            from {h-schema}share
            """;

    Optional<ShareRow> share(UUID id) {
        return shares(query(SHARE_COLUMNS + " where id = :id").setParameter("id", id)).stream()
                .findFirst();
    }

    List<ShareRow> liveSharesOfPerson(UUID personId) {
        return shares(query(SHARE_COLUMNS + " where person_id = :person and ended_at is null order by started_at")
                .setParameter("person", personId));
    }

    Optional<ShareRow> liveShare(UUID personId, UUID managerId) {
        return shares(query(SHARE_COLUMNS + " where person_id = :person and manager_id = :manager and ended_at is null")
                        .setParameter("person", personId)
                        .setParameter("manager", managerId))
                .stream()
                .findFirst();
    }

    void insertShare(UUID id, UUID personId, UUID managerId, UUID codeId, List<UUID> categories, boolean body) {
        query("""
                        insert into {h-schema}share (id, person_id, manager_id, code_id, categories, body, started_at)
                        values (:id, :person, :manager, :code, cast(string_to_array(:cats, ',') as uuid[]), :body, now())
                        """)
                .setParameter("id", id)
                .setParameter("person", personId)
                .setParameter("manager", managerId)
                .setParameter("code", codeId)
                .setParameter("cats", join(categories))
                .setParameter("body", body)
                .executeUpdate();
    }

    void updateShare(UUID id, List<UUID> categories, boolean body) {
        query("""
                        update {h-schema}share
                        set categories = cast(string_to_array(:cats, ',') as uuid[]), body = :body, updated_at = now()
                        where id = :id and ended_at is null
                        """)
                .setParameter("cats", join(categories))
                .setParameter("body", body)
                .setParameter("id", id)
                .executeUpdate();
    }

    void endShare(UUID id, String by) {
        query("""
                        update {h-schema}share set ended_at = now(), ended_by = :by, updated_at = now()
                        where id = :id and ended_at is null
                        """).setParameter("by", by).setParameter("id", id).executeUpdate();
    }

    /** The bound manager's own labels for their people, sealed, by share (FR-SHR-06). */
    Map<UUID, String> sealedLabels(UUID managerId) {
        Map<UUID, String> out = new HashMap<>();
        for (Object row : query(
                        "select id, label from {h-schema}share where manager_id = :manager and label is not null")
                .setParameter("manager", managerId)
                .getResultList()) {
            Object[] r = (Object[]) row;
            out.put((UUID) r[0], (String) r[1]);
        }
        return out;
    }

    /** Sets or clears the manager's label for a person (FR-SHR-06). */
    void setLabel(UUID shareId, @Nullable String sealedLabel) {
        query("update {h-schema}share set label = :label, updated_at = now() where id = :id")
                .setParameter("label", sealedLabel)
                .setParameter("id", shareId)
                .executeUpdate();
    }

    /** Records a manager's look, and when they last looked (FR-SHR-07). */
    void recordView(UUID shareId, String page) {
        query("insert into {h-schema}share_view (id, share_id, page, viewed_at) values (:id, :share, :page, now())")
                .setParameter("id", UUID.randomUUID())
                .setParameter("share", shareId)
                .setParameter("page", page)
                .executeUpdate();
        query("update {h-schema}share set last_viewed_at = now() where id = :id")
                .setParameter("id", shareId)
                .executeUpdate();
    }

    List<Object[]> views(UUID shareId, Instant since) {
        List<Object[]> out = new ArrayList<>();
        for (Object row : query("""
                        select viewed_at, page from {h-schema}share_view
                        where share_id = :share and viewed_at >= :since
                        order by viewed_at desc
                        limit 500
                        """)
                .setParameter("share", shareId)
                .setParameter("since", OffsetDateTime.ofInstant(since, java.time.ZoneOffset.UTC))
                .getResultList()) {
            out.add((Object[]) row);
        }
        return out;
    }

    /** The people sharing with the bound manager, live or ended in the last week (FR-SHR-06, FR-SHR-09). */
    record PersonRef(UUID shareId, UUID personId, @Nullable String preferredName, boolean privateCustody) {}

    List<PersonRef> people() {
        List<PersonRef> out = new ArrayList<>();
        for (Object row : query(
                        "select share_id, person_id, preferred_name, private_custody from {h-schema}sharing_people()")
                .getResultList()) {
            Object[] r = (Object[]) row;
            out.add(new PersonRef((UUID) r[0], (UUID) r[1], (String) r[2], (Boolean) r[3]));
        }
        return out;
    }

    // ---- Helpers --------------------------------------------------------------------------------

    private List<ShareRow> shares(Query query) {
        List<ShareRow> out = new ArrayList<>();
        for (Object row : query.getResultList()) {
            Object[] r = (Object[]) row;
            out.add(new ShareRow(
                    (UUID) r[0],
                    (UUID) r[1],
                    (UUID) r[2],
                    split((String) r[3]).stream().map(UUID::fromString).toList(),
                    (Boolean) r[4],
                    instant(r[5]),
                    instant(r[6]),
                    instant(r[7])));
        }
        return out;
    }

    static Instant instant(Object value) {
        return switch (value) {
            case null -> null;
            case Instant i -> i;
            case OffsetDateTime o -> o.toInstant();
            case Timestamp t -> t.toInstant();
            default -> throw new IllegalStateException("Not a time: " + value.getClass());
        };
    }

    private static List<String> split(String joined) {
        if (joined == null || joined.isBlank()) {
            return List.of();
        }
        return Arrays.stream(joined.split(",")).filter(s -> !s.isBlank()).toList();
    }

    private static String join(List<UUID> ids) {
        return ids.stream().map(UUID::toString).collect(Collectors.joining(","));
    }

    private Query query(String sql) {
        return entityManager.createNativeQuery(sql);
    }

    private static Object single(Query query) {
        return query.getSingleResult();
    }
}
