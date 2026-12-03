package app.relentless.keys;

import app.relentless.auth.SessionEnded;
import app.relentless.common.crypto.UserKeys;
import app.relentless.common.db.RowLevelSecurity;
import app.relentless.keys.KeysApi.KeyCopyView;
import app.relentless.keys.KeysApi.KeyCustody;
import app.relentless.keys.KeysApi.KeyStatusResponse;
import app.relentless.privacy.AuditAction;
import app.relentless.privacy.AuditActor;
import app.relentless.privacy.AuditService;
import java.util.Base64;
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

    KeysService(UserKeys keys, RowLevelSecurity rowLevelSecurity, AuditService audit, KeysProperties properties) {
        this.keys = keys;
        this.rowLevelSecurity = rowLevelSecurity;
        this.audit = audit;
        this.properties = properties;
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
        if (!properties.privateOffered()) {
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
                properties.privateOffered(),
                keys.copies(userId).stream().map(KeysService::view).toList());
    }

    private static KeyCopyView view(UserKeys.CopyView copy) {
        return new KeyCopyView(copy.id(), copy.kind(), copy.label(), copy.createdAt(), copy.lastUsedAt());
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
