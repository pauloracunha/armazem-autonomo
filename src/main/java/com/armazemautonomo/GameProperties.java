package com.armazemautonomo;

import com.armazemautonomo.sim.SimulationLimits;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Configuração do jogo ({@code game.*} em application.properties).
 */
@ConfigurationProperties(prefix = "game")
public record GameProperties(int maxOpsPerTick, int maxCallDepth, int maxLogLines) {

    public SimulationLimits limits() {
        return new SimulationLimits(maxOpsPerTick, maxCallDepth, maxLogLines);
    }
}
