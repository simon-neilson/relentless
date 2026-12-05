package app.relentless.money;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * The operator's switch for Money while it's built ({@code relentless.money.enabled}, SPEC M20).
 * Off, every money endpoint answers 404. Each person also turns Money on for themselves (FR-MON-01).
 */
@ConfigurationProperties("relentless.money")
public record MoneyProperties(boolean enabled) {}
