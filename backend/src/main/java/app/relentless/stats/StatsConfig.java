package app.relentless.stats;

import app.relentless.engine.EnergyModel;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class StatsConfig {

    /** The engine with every built-in method; a new method is registered in {@link EnergyModel#standard()}. */
    @Bean
    EnergyModel energyModel() {
        return EnergyModel.standard();
    }
}
