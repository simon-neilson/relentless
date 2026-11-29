package app.relentless.auth;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.argon2.Argon2PasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

@Configuration
class PasswordConfig {

    private static final int SALT_BYTES = 16;
    private static final int HASH_BYTES = 32;

    /** Argon2id (FR-ACC-01). Hashes record their parameters, so these can be raised later. */
    @Bean
    PasswordEncoder passwordEncoder(AuthProperties properties) {
        AuthProperties.Argon2Settings argon2 = properties.argon2();
        return new Argon2PasswordEncoder(
                SALT_BYTES, HASH_BYTES, argon2.parallelism(), argon2.memoryKib(), argon2.iterations());
    }
}
