package com.armazemautonomo.economy;

import com.armazemautonomo.sim.RunResult;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Optional;
import java.util.Set;

/**
 * Medalhas por técnica: cada uma premia um jeito de programar, não só faturar mais.
 * Todas são conferidas no servidor a partir do {@link RunResult}; cada medalha nova dá {@link #XP} de experiência.
 */
public enum Medal {

    GRADE_S("nota-s", "Nota S", "Feche um turno livre com nota S."),
    PUNCTUAL("pontual", "Pontualidade", "Entregue todos os pedidos de um turno no prazo."),
    MAX_COMBO("combo-maximo", "Combo máximo", "Chegue ao combo ×2 num turno."),
    GOLDEN("dourado", "Ouro na mão", "Entregue um pedido dourado."),
    CLEAN_TRAFFIC("transito-limpo", "Trânsito limpo",
            "Jogue " + Medal.CLEAN_STREAK + " turnos livres seguidos com entregas e sem nenhuma batida."),
    LEAN_CODE("codigo-enxuto", "Código enxuto",
            "Entregue todos os pedidos de um turno com menos de " + Medal.LEAN_TOKENS + " tokens de código."),
    TUNED_FLEET("frota-afinada", "Frota afinada",
            "Com " + Medal.FLEET_ROBOTS + " robôs ou mais, entregue todos os pedidos sem nenhuma batida."),
    MARATHON("maratona", "Maratona", "Jogue " + Medal.MARATHON_SHIFTS + " turnos livres."),
    BRANCH("filial", "Rede de filiais", "Abra uma filial."),
    CHALLENGER("desafiante", "Desafiante", "Entregue pelo menos um pedido no desafio do dia."),
    PODIUM("podio", "Pódio", "Fique entre os 3 primeiros do ranking do desafio do dia.");

    public static final long XP = 250;
    public static final int CLEAN_STREAK = 10;
    public static final int LEAN_TOKENS = 40;
    public static final int FLEET_ROBOTS = 4;
    public static final int MARATHON_SHIFTS = 100;

    private final String id;
    private final String label;
    private final String description;

    Medal(String id, String label, String description) {
        this.id = id;
        this.label = label;
        this.description = description;
    }

    public String id() {
        return id;
    }

    public String label() {
        return label;
    }

    public String description() {
        return description;
    }

    public static Optional<Medal> find(String id) {
        return Arrays.stream(values()).filter(m -> m.id.equals(id)).findFirst();
    }

    /** Sem batida (BUMP nem BLOCKED) e com pelo menos uma entrega. */
    public static boolean clean(RunResult result) {
        return result.delivered() > 0 && result.count(RunResult.EventType.BUMP) == 0
                && result.count(RunResult.EventType.BLOCKED) == 0;
    }

    /**
     * Medalhas que um turno conquista.
     *
     * @param robots      robôs em campo
     * @param cleanStreak turnos livres seguidos sem batida, contando este (0 no desafio do dia)
     * @param shifts      turnos livres já jogados, contando este
     */
    public static Set<Medal> earnedBy(RunResult result, int robots, int cleanStreak, int shifts) {
        Set<Medal> medals = EnumSet.noneOf(Medal.class);
        boolean all = result.totalOrders() > 0 && result.delivered() == result.totalOrders()
                && result.status() == RunResult.Status.FINISHED;
        if (result.totalOrders() > 0 && ShiftGrade.of(result) == ShiftGrade.S) {
            medals.add(GRADE_S);
        }
        if (all && result.onTime() == result.totalOrders()) {
            medals.add(PUNCTUAL);
        }
        boolean maxCombo = result.frames().stream().flatMap(f -> f.events().stream())
                .anyMatch(e -> e.type() == RunResult.EventType.COMBO && "2.0".equals(e.detail()));
        if (maxCombo) {
            medals.add(MAX_COMBO);
        }
        if (result.count(RunResult.EventType.GOLDEN) > 0) {
            medals.add(GOLDEN);
        }
        if (cleanStreak >= CLEAN_STREAK) {
            medals.add(CLEAN_TRAFFIC);
        }
        if (all && result.codeSize() < LEAN_TOKENS) {
            medals.add(LEAN_CODE);
        }
        if (all && robots >= FLEET_ROBOTS && clean(result)) {
            medals.add(TUNED_FLEET);
        }
        if (shifts >= MARATHON_SHIFTS) {
            medals.add(MARATHON);
        }
        return medals;
    }
}
