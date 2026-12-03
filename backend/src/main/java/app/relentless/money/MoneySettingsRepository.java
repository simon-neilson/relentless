package app.relentless.money;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface MoneySettingsRepository extends JpaRepository<MoneySettings, UUID> {}
