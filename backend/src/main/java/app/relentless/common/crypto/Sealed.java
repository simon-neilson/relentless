package app.relentless.common.crypto;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.hibernate.annotations.Type;

/**
 * A health value stored encrypted with the person's own data key (SPEC FR-KEY-01, ADR 0011).
 *
 * <p>The column is {@code bytea}. Each value is bound to its user and to the name given here, so
 * moved to another row's owner or another column it no longer opens. The name must be the column's
 * own {@code table.column}: the sealing backfill and the column guard test rely on it.
 *
 * <p>The entity must be read and written in a transaction bound to its user ({@link
 * app.relentless.common.db.RowLevelSecurity#bindUser}), which every service already does.
 */
@Target(ElementType.FIELD)
@Retention(RetentionPolicy.RUNTIME)
@Type(SealedType.class)
public @interface Sealed {

    /** The column, as {@code table.column}, for example {@code food_entry.kcal}. */
    String value();
}
