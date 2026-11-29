package app.relentless.sync;

import jakarta.persistence.AttributeConverter;
import jakarta.persistence.Converter;
import java.util.Locale;

/** Stores {@link RefLink} in lower case, as the table's check expects. */
@Converter
class RefLinkConverter implements AttributeConverter<RefLink, String> {

    @Override
    public String convertToDatabaseColumn(RefLink link) {
        return link == null ? null : link.name().toLowerCase(Locale.ROOT);
    }

    @Override
    public RefLink convertToEntityAttribute(String value) {
        return value == null ? null : RefLink.valueOf(value.toUpperCase(Locale.ROOT));
    }
}
