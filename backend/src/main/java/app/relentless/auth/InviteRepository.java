package app.relentless.auth;

import jakarta.persistence.LockModeType;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;

interface InviteRepository extends JpaRepository<Invite, UUID> {

    /** Locks the row, so an invite can't be redeemed twice by concurrent registrations. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<Invite> findByCodeHash(byte[] codeHash);
}
