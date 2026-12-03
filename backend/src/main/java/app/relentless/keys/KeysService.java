package app.relentless.keys;

import app.relentless.admin.AdminAccess;
import app.relentless.auth.SessionEnded;
import app.relentless.common.crypto.ApprovalSeal;
import app.relentless.common.crypto.UserKeys;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.keys.KeysApi.KeyCopyView;
import app.relentless.keys.KeysApi.KeyCustody;
import app.relentless.keys.KeysApi.KeyStatusResponse;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.ErrorResponseException;

/** Your key (SPEC §4.23): custody, copies and the recovery code, each change audited. */
@Service
class KeysService {

    private final UserKeys keys;
    private final RowLevelSecurity rowLevelSecurity;
    private final AuditService audit;
    private final KeysProperties properties;
    private final AdminAccess admins;
    private final KeyApprovalRepository approvals;
    private final Clock clock;
    private final SecureRandom random = new SecureRandom();

    /** How long a new device's request waits (FR-KEY-05). */
    static final Duration APPROVAL_LIFETIME = Duration.ofMinutes(10);

    /** Wrong codes an account's waiting requests survive. */
    static final int WRONG_CODES = 5;

    KeysService(
            UserKeys keys,
            RowLevelSecurity rowLevelSecurity,
            AuditService audit,
            KeysProperties properties,
            AdminAccess admins,
            KeyApprovalRepository approvals,
            Clock clock) {
        this.keys = keys;
        this.rowLevelSecurity = rowLevelSecurity;
        this.audit = audit;
        this.properties = properties;
        this.admins = admins;
        this.approvals = approvals;
        this.clock = clock;
    }

    /** A new device asks to be approved: it gets a six-digit code to type on an unlocked one. */
    @Transactional
    KeysApi.KeyApprovalStarted startApproval(UUID userId, UUID sessionId, KeysApi.StartKeyApprovalRequest request) {
        rowLevelSecurity.bindUser(userId);
        if (sessionId == null) {
            throw badRequest("Only a signed-in device can ask to be approved");
        }
        byte[] publicKey;
        try {
            publicKey = Base64.getUrlDecoder().decode(request.publicKey());
        } catch (IllegalArgumentException e) {
            throw badRequest("The public key isn't base64url");
        }
        if (publicKey.length != ApprovalSeal.KEY_BYTES) {
            throw badRequest("The public key isn't an X25519 key");
        }
        Instant now = clock.instant();
        // A device asks once at a time: a new request replaces its old one.
        approvals.findByUserId(userId).stream()
                .filter(a ->
                        a.getSessionId().equals(sessionId) || a.getExpiresAt().isBefore(now))
                .forEach(approvals::delete);
        approvals.flush();
        String code = String.format("%06d", random.nextInt(1_000_000));
        KeyApproval approval = approvals.save(new KeyApproval(
                UUID.randomUUID(),
                userId,
                sessionId,
                request.label().strip(),
                codeHash(userId, code),
                publicKey,
                now.plus(APPROVAL_LIFETIME)));
        return new KeysApi.KeyApprovalStarted(approval.getId(), code, approval.getExpiresAt());
    }

    /**
     * An unlocked device approves the new one showing {@code code}: the new device gets a copy of its
     * own, sealed so only it can open it. False when no waiting request has that code.
     */
    @Transactional
    boolean approve(UUID userId, String code) {
        rowLevelSecurity.bindUser(userId);
        Instant now = clock.instant();
        byte[] hash = codeHash(userId, code.strip());
        List<KeyApproval> waiting = approvals.findByUserId(userId).stream()
                .filter(a -> a.getSealed() == null && a.getExpiresAt().isAfter(now))
                .toList();
        KeyApproval match = waiting.stream()
                .filter(a -> MessageDigest.isEqual(a.getCodeHash(), hash))
                .findFirst()
                .orElse(null);
        if (match == null) {
            // Six digits are few, so wrong guesses void every waiting request after a handful.
            for (KeyApproval a : waiting) {
                a.wrongCode();
                if (a.getWrongCodes() >= WRONG_CODES) {
                    approvals.delete(a);
                }
            }
            return false;
        }
        String header = keys.approvedDeviceCopy(userId, match.getLabel(), match.getSessionId());
        match.setSealed(ApprovalSeal.seal(match.getPublicKey(), header.getBytes(StandardCharsets.US_ASCII)));
        audit.record(userId, AuditActor.USER, AuditAction.KEY_COPY_ADDED, "key_approval", match.getId());
        return true;
    }

    /** The new device collects its request: once approved, its sealed copy, given once. */
    @Transactional
    KeysApi.KeyApprovalView collect(UUID userId, UUID sessionId, UUID id) {
        rowLevelSecurity.bindUser(userId);
        KeyApproval approval = approvals
                .findByIdAndUserId(id, userId)
                .filter(a -> a.getSessionId().equals(sessionId))
                .orElse(null);
        if (approval == null) {
            return new KeysApi.KeyApprovalView(KeysApi.KeyApprovalStatus.EXPIRED, null);
        }
        if (approval.getSealed() != null) {
            approvals.delete(approval);
            return new KeysApi.KeyApprovalView(
                    KeysApi.KeyApprovalStatus.APPROVED,
                    Base64.getUrlEncoder().withoutPadding().encodeToString(approval.getSealed()));
        }
        if (approval.getExpiresAt().isBefore(clock.instant())) {
            approvals.delete(approval);
            return new KeysApi.KeyApprovalView(KeysApi.KeyApprovalStatus.EXPIRED, null);
        }
        return new KeysApi.KeyApprovalView(KeysApi.KeyApprovalStatus.WAITING, null);
    }

    private static byte[] codeHash(UUID userId, String code) {
        try {
            return MessageDigest.getInstance("SHA-256").digest((userId + ":" + code).getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is missing from this Java runtime", e);
        }
    }

    @Transactional(readOnly = true)
    KeyStatusResponse status(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        return statusBound(userId);
    }

    @Transactional
    KeyCopyView addCopy(UUID userId, UUID sessionId, KeysApi.AddKeyCopyRequest request) {
        rowLevelSecurity.bindUser(userId);
        byte[] secret;
        try {
            secret = Base64.getUrlDecoder().decode(request.secret());
        } catch (IllegalArgumentException e) {
            throw badRequest("The secret isn't base64url");
        }
        UserKeys.CopyView copy;
        try {
            copy = keys.addCopy(userId, request.kind(), request.label(), secret, request.credentialId(), sessionId);
        } catch (IllegalArgumentException e) {
            throw badRequest(e.getMessage());
        }
        audit.record(userId, AuditActor.USER, AuditAction.KEY_COPY_ADDED, "data_key_copy", copy.id());
        return view(copy);
    }

    @Transactional
    boolean removeCopy(UUID userId, UUID copyId) {
        rowLevelSecurity.bindUser(userId);
        boolean removed;
        try {
            removed = keys.removeCopy(userId, copyId);
        } catch (IllegalStateException e) {
            throw conflict(e.getMessage());
        }
        if (removed) {
            audit.record(userId, AuditActor.USER, AuditAction.KEY_COPY_REMOVED, "data_key_copy", copyId);
        }
        return removed;
    }

    @Transactional
    String newRecoveryCode(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        String code = keys.newRecoveryCode(userId);
        audit.record(userId, AuditActor.USER, AuditAction.KEY_RECOVERY_CODE_MADE, "data_key_copy", null);
        return code;
    }

    @Transactional
    KeyStatusResponse goPrivate(UUID userId) {
        if (!privateOffered(userId)) {
            throw new ErrorResponseException(HttpStatus.NOT_FOUND);
        }
        rowLevelSecurity.bindUser(userId);
        if (keys.custody(userId) == UserKeys.Custody.STANDARD) {
            try {
                keys.goPrivate(userId);
            } catch (IllegalStateException e) {
                throw conflict(e.getMessage());
            }
            audit.record(userId, AuditActor.USER, AuditAction.KEY_CUSTODY_PRIVATE, "app_user", userId);
        }
        return statusBound(userId);
    }

    @Transactional
    KeyStatusResponse goStandard(UUID userId) {
        rowLevelSecurity.bindUser(userId);
        if (keys.custody(userId) == UserKeys.Custody.PRIVATE) {
            keys.goStandard(userId);
            audit.record(userId, AuditActor.USER, AuditAction.KEY_CUSTODY_STANDARD, "app_user", userId);
        }
        return statusBound(userId);
    }

    /** A signed-out device's copy goes with its session, in the same transaction (FR-KEY-03). */
    @EventListener
    void sessionEnded(SessionEnded event) {
        keys.sessionEnded(event.userId(), event.sessionId());
    }

    private KeyStatusResponse statusBound(UUID userId) {
        KeyCustody custody =
                keys.custody(userId) == UserKeys.Custody.PRIVATE ? KeyCustody.PRIVATE : KeyCustody.STANDARD;
        return new KeyStatusResponse(
                custody,
                privateOffered(userId),
                keys.copies(userId).stream().map(KeysService::view).toList());
    }

    /**
     * Whether this account may choose Private: everyone once the operator's switch is on, and admins
     * before that, so Private can be tried on real phones without offering it to anyone else.
     */
    private boolean privateOffered(UUID userId) {
        boolean offered = properties.privateOffered() || admins.isAdmin(userId);
        rowLevelSecurity.bindUser(userId);
        return offered;
    }

    private static KeyCopyView view(UserKeys.CopyView copy) {
        return new KeyCopyView(
                copy.id(), copy.kind(), copy.label(), copy.credentialId(), copy.createdAt(), copy.lastUsedAt());
    }

    private static ErrorResponseException badRequest(String detail) {
        return new ErrorResponseException(
                HttpStatus.BAD_REQUEST, ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detail), null);
    }

    private static ErrorResponseException conflict(String detail) {
        return new ErrorResponseException(
                HttpStatus.CONFLICT, ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, detail), null);
    }
}
