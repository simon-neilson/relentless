package app.relentless.common.crypto;

import app.relentless.common.db.RowLevelSecurity;
import java.io.Serializable;
import java.lang.reflect.Field;
import java.lang.reflect.ParameterizedType;
import java.math.BigDecimal;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;
import org.hibernate.Session;
import org.hibernate.engine.spi.SharedSessionContractImplementor;
import org.hibernate.resource.beans.spi.ManagedBeanRegistry;
import org.hibernate.service.ServiceRegistry;
import org.hibernate.type.descriptor.WrapperOptions;
import org.hibernate.usertype.UserType;
import org.hibernate.usertype.UserTypeCreationContext;

/**
 * Stores a {@link Sealed} field as {@code bytea}, encrypted with its owner's data key.
 *
 * <p>The value is kept as text (a number's plain digits, a date's ISO form, a list as JSON), then
 * sealed by {@link SealedValues}. The owner is the user the transaction is bound to.
 */
public final class SealedType implements UserType<Object> {

    private final String field;
    private final Codec codec;
    private final ServiceRegistry services;
    private volatile SealedValues values;

    /**
     * Hibernate makes one for each sealed field through this constructor. (Without it, Hibernate
     * would ask Spring for the type, which shares one instance between every field.)
     */
    public SealedType(Sealed sealed, UserTypeCreationContext context) {
        this.field = sealed.value();
        this.services = context.getServiceRegistry();
        this.codec = Codec.of(javaType(context), field);
    }

    /**
     * The field's declared type, generics included. Hibernate's member details live in a library
     * the app doesn't compile against, so they're reached by reflection.
     */
    private static java.lang.reflect.Type javaType(UserTypeCreationContext context) {
        try {
            Object details =
                    UserTypeCreationContext.class.getMethod("getMemberDetails").invoke(context);
            Object member = details.getClass().getMethod("toJavaMember").invoke(details);
            return ((Field) member).getGenericType();
        } catch (ReflectiveOperationException | ClassCastException e) {
            throw new IllegalStateException("A sealed value must be a field", e);
        }
    }

    @Override
    public int getSqlType() {
        return Types.VARBINARY;
    }

    @Override
    @SuppressWarnings("unchecked")
    public Class<Object> returnedClass() {
        return (Class<Object>) codec.type;
    }

    @Override
    public Object nullSafeGet(ResultSet rs, int position, WrapperOptions options) throws SQLException {
        byte[] stored = rs.getBytes(position);
        if (stored == null) {
            return null;
        }
        return codec.parse.apply(values().open(owner(options), field, stored));
    }

    @Override
    public void nullSafeSet(PreparedStatement st, Object value, int index, WrapperOptions options) throws SQLException {
        if (value == null) {
            st.setNull(index, Types.VARBINARY);
            return;
        }
        st.setBytes(index, values().seal(owner(options), field, codec.format.apply(value)));
    }

    @Override
    public Object deepCopy(Object value) {
        return value instanceof List<?> list ? new ArrayList<>(list) : value;
    }

    @Override
    public boolean isMutable() {
        return codec.type == List.class;
    }

    @Override
    public boolean equals(Object a, Object b) {
        if (a instanceof BigDecimal x && b instanceof BigDecimal y) {
            return x.compareTo(y) == 0 && x.scale() == y.scale();
        }
        return Objects.equals(a, b);
    }

    @Override
    public int hashCode(Object value) {
        return Objects.hashCode(value);
    }

    @Override
    public Serializable disassemble(Object value) {
        return (Serializable) deepCopy(value);
    }

    @Override
    public Object assemble(Serializable cached, Object owner) {
        return deepCopy(cached);
    }

    private UUID owner(WrapperOptions options) {
        SharedSessionContractImplementor session = options.getSession();
        Object user = session instanceof Session s ? s.getProperties().get(RowLevelSecurity.BOUND_USER) : null;
        if (user instanceof UUID id) {
            return id;
        }
        throw new IllegalStateException(
                "A sealed value (" + field + ") was used outside a transaction bound to its user");
    }

    private SealedValues values() {
        SealedValues current = values;
        if (current == null) {
            current = services.requireService(ManagedBeanRegistry.class)
                    .getBean(SealedValues.class)
                    .getBeanInstance();
            values = current;
        }
        return current;
    }

    /** How a field's Java value is written as text and read back. */
    private record Codec(Class<?> type, Function<Object, String> format, Function<String, Object> parse) {

        static Codec of(java.lang.reflect.Type type, String field) {
            if (type == String.class) {
                return new Codec(String.class, Object::toString, s -> s);
            }
            if (type == BigDecimal.class) {
                return new Codec(BigDecimal.class, v -> ((BigDecimal) v).toPlainString(), BigDecimal::new);
            }
            if (type == Integer.class) {
                return new Codec(Integer.class, Object::toString, Integer::valueOf);
            }
            if (type == Short.class) {
                return new Codec(Short.class, Object::toString, Short::valueOf);
            }
            if (type == Long.class) {
                return new Codec(Long.class, Object::toString, Long::valueOf);
            }
            if (type == LocalDate.class) {
                return new Codec(LocalDate.class, Object::toString, LocalDate::parse);
            }
            if (type instanceof ParameterizedType list
                    && list.getRawType() == List.class
                    && list.getActualTypeArguments()[0] == String.class) {
                return new Codec(List.class, StringLists::format, StringLists::parse);
            }
            throw new IllegalArgumentException("A sealed field can't be a " + type.getTypeName() + ": " + field);
        }
    }
}
