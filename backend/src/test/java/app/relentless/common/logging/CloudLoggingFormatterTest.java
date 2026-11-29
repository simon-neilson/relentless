package app.relentless.common.logging;

import static org.assertj.core.api.Assertions.assertThat;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.pattern.ThrowableProxyConverter;
import ch.qos.logback.classic.spi.LoggingEvent;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class CloudLoggingFormatterTest {

    private final LoggerContext context = new LoggerContext();
    private final Logger logger = context.getLogger("app.relentless.Example");

    @Test
    void writesOneJsonObjectWithCloudLoggingSeverity() {
        CloudLoggingFormatter formatter = new CloudLoggingFormatter(null, converter(), null);
        LoggingEvent event =
                new LoggingEvent("fqcn", logger, Level.WARN, "Session {} revoked", null, new Object[] {42});

        JsonNode line = JsonMapper.builder().build().readTree(formatter.format(event));

        assertThat(line.get("severity").stringValue()).isEqualTo("WARNING");
        assertThat(line.get("message").stringValue()).isEqualTo("Session 42 revoked");
        assertThat(line.get("logger").stringValue()).isEqualTo("app.relentless.Example");
        assertThat(line.has("timestamp")).isTrue();
        assertThat(line.has("stack_trace")).isFalse();
    }

    @Test
    void includesTheStackTraceForErrorReporting() {
        CloudLoggingFormatter formatter = new CloudLoggingFormatter(null, converter(), null);
        LoggingEvent event = new LoggingEvent(
                "fqcn", logger, Level.ERROR, "Failed", new IllegalStateException("boom"), new Object[0]);

        JsonNode line = JsonMapper.builder().build().readTree(formatter.format(event));

        assertThat(line.get("severity").stringValue()).isEqualTo("ERROR");
        assertThat(line.get("stack_trace").stringValue()).contains("IllegalStateException", "boom");
    }

    private ThrowableProxyConverter converter() {
        ThrowableProxyConverter converter = new ThrowableProxyConverter();
        converter.setContext(context);
        converter.start();
        return converter;
    }
}
