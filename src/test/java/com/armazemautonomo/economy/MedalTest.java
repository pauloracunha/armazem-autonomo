package com.armazemautonomo.economy;

import com.armazemautonomo.sim.RunResult;
import com.armazemautonomo.sim.RunResult.Event;
import com.armazemautonomo.sim.RunResult.EventType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class MedalTest {

    private static RunResult run(int delivered, int onTime, int total, int codeSize, Event... events) {
        var frame = new RunResult.Frame(1, List.of(), List.of(), List.of(events), null);
        return new RunResult(RunResult.Status.FINISHED, "", null, 100, 0, codeSize, delivered, onTime, total,
                100, List.of(frame), List.of());
    }

    private static Event event(EventType type, String detail) {
        return new Event(0, type, detail, 0);
    }

    @Test
    void turnoPerfeitoComCodigoCurtoGanhaVariasMedalhas() {
        RunResult result = run(4, 4, 4, 30, event(EventType.EXPRESS, ""), event(EventType.EXPRESS, ""),
                event(EventType.EXPRESS, ""), event(EventType.EXPRESS, ""), event(EventType.COMBO, "2.0"),
                event(EventType.GOLDEN, ""));
        assertThat(Medal.earnedBy(result, 4, 1, 1)).containsExactlyInAnyOrder(Medal.GRADE_S, Medal.PUNCTUAL,
                Medal.MAX_COMBO, Medal.GOLDEN, Medal.LEAN_CODE, Medal.TUNED_FLEET);
    }

    @Test
    void turnoComumNaoGanhaNada() {
        RunResult result = run(3, 2, 4, 120, event(EventType.BUMP, "east"), event(EventType.COMBO, "1.3"));
        assertThat(Medal.earnedBy(result, 2, 0, 5)).isEmpty();
        assertThat(Medal.clean(result)).isFalse();
    }

    @Test
    void frotaAfinadaExigeQuatroRobosSemBatida() {
        RunResult blocked = run(4, 4, 4, 200, event(EventType.BLOCKED, "east"));
        assertThat(Medal.earnedBy(blocked, 4, 0, 1)).doesNotContain(Medal.TUNED_FLEET);
        RunResult clean = run(4, 4, 4, 200);
        assertThat(Medal.earnedBy(clean, 3, 1, 1)).doesNotContain(Medal.TUNED_FLEET);
        assertThat(Medal.earnedBy(clean, 4, 1, 1)).contains(Medal.TUNED_FLEET);
    }

    @Test
    void sequenciaSemBatidaEMaratona() {
        RunResult clean = run(2, 1, 4, 200);
        assertThat(Medal.clean(clean)).isTrue();
        assertThat(Medal.clean(run(0, 0, 4, 200))).as("sem entrega não conta").isFalse();
        assertThat(Medal.earnedBy(clean, 1, Medal.CLEAN_STREAK - 1, 1)).doesNotContain(Medal.CLEAN_TRAFFIC);
        assertThat(Medal.earnedBy(clean, 1, Medal.CLEAN_STREAK, 1)).contains(Medal.CLEAN_TRAFFIC);
        assertThat(Medal.earnedBy(clean, 1, 0, Medal.MARATHON_SHIFTS)).contains(Medal.MARATHON);
    }

    @Test
    void idsUnicos() {
        assertThat(List.of(Medal.values()).stream().map(Medal::id).distinct().count())
                .isEqualTo(Medal.values().length);
        assertThat(Medal.find("nota-s")).contains(Medal.GRADE_S);
    }
}
