package app.relentless.common.logging;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.pattern.ThrowableProxyConverter;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxy;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.logging.StackTracePrinter;
import org.springframework.boot.logging.structured.JsonWriterStructuredLogFormatter;
import org.springframework.boot.logging.structured.StructuredLoggingJsonMembersCustomizer;

/**
 * One JSON object per log line, in the shape Google Cloud Logging understands: {@code severity}
 * sets the log level, and {@code stack_trace} lets Error Reporting pick up exceptions.
 *
 * <p>Enabled in the {@code prod} profile through {@code logging.structured.format.console}. Only
 * the message and logger metadata are written. Nothing logs request bodies, and code must never
 * log health data, emails or tokens (NFR-OBS-01).
 */
public class CloudLoggingFormatter extends JsonWriterStructuredLogFormatter<ILoggingEvent> {

    public CloudLoggingFormatter(
            @Nullable StackTracePrinter stackTracePrinter,
            ThrowableProxyConverter throwableProxyConverter,
            @Nullable StructuredLoggingJsonMembersCustomizer<?> customizer) {
        super(
                members -> {
                    members.add("timestamp", event -> event.getInstant().toString());
                    members.add("severity", event -> severity(event.getLevel()));
                    members.add("message", ILoggingEvent::getFormattedMessage);
                    members.add("logger", ILoggingEvent::getLoggerName);
                    members.add("thread", ILoggingEvent::getThreadName);
                    members.add("stack_trace", event -> event)
                            .whenNotNull(ILoggingEvent::getThrowableProxy)
                            .as(event -> stackTrace(event, stackTracePrinter, throwableProxyConverter));
                },
                customizer);
    }

    private static String severity(Level level) {
        return switch (level.toInt()) {
            case Level.ERROR_INT -> "ERROR";
            case Level.WARN_INT -> "WARNING";
            case Level.INFO_INT -> "INFO";
            default -> "DEBUG";
        };
    }

    private static String stackTrace(
            ILoggingEvent event, @Nullable StackTracePrinter printer, ThrowableProxyConverter converter) {
        if (printer != null && event.getThrowableProxy() instanceof ThrowableProxy proxy) {
            return printer.printStackTraceToString(proxy.getThrowable());
        }
        return converter.convert(event);
    }
}
