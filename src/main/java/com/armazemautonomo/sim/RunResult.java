package com.armazemautonomo.sim;

import java.util.List;

/**
 * Resultado completo de um turno, incluindo o replay quadro a quadro.
 *
 * @param earnings dinheiro ganho no turno (entregas no prazo pagam o valor cheio; atrasadas, metade)
 */
public record RunResult(
        Status status,
        String message,
        ScriptError error,
        int ticks,
        long operations,
        int codeSize,
        int delivered,
        int onTime,
        int totalOrders,
        long earnings,
        List<Frame> frames,
        List<LogLine> logs) {

    /** FINISHED: o turno acabou normalmente. RUNTIME_ERROR: um robô travou com erro no script. */
    public enum Status { FINISHED, RUNTIME_ERROR }

    /** {@code scope}: em qual aba está a linha (script comum ou o do próprio robô). */
    public record ScriptError(int robot, FleetProgram.Scope scope, int line, String message) { }

    /**
     * @param stock unidades em cada estante, na ordem da planta (linha a linha); nulo com estoque infinito
     */
    public record Frame(int tick, List<RobotSnapshot> robots, List<Integer> deliveredOrders, List<Event> events,
                        List<Integer> stock) { }

    /** {@code holding}: o primeiro item carregado; {@code cargo}: todos (caçamba com mais de uma vaga). */
    public record RobotSnapshot(int id, int x, int y, String holding, List<String> cargo) { }

    /** {@code amount}: valor pago na entrega (zero nos demais eventos). */
    public record Event(int robot, EventType type, String detail, int amount) { }

    /**
     * EXPRESS: bônus de entrega rápida (logo após o DELIVER). BONUS: turno completo antes do fim (robô -1).
     * RETURN: item devolvido à estante com drop(). COMBO: bônus de entregas seguidas sem batida (detalhe:
     * o multiplicador, como "1.3"). GOLDEN: o pedido entregue era dourado. PARTIAL: uma unidade de um pedido
     * composto (detalhe: quantas faltam). Mutadores: SLIP (escorregou), BREAKDOWN (entrou em pane),
     * BROKEN (ação recusada em pane), REPAIR (conserto; detalhe: quantos faltam).
     */
    public enum EventType { BUMP, BLOCKED, PICK, PICK_FAILED, DELIVER, DROP_FAILED, EXPRESS, BONUS, RETURN, COMBO,
        GOLDEN, PARTIAL, SLIP, BREAKDOWN, BROKEN, REPAIR }

    public record LogLine(int tick, int robot, String text) { }

    /** Quantos eventos deste tipo aconteceram no turno. */
    public long count(EventType type) {
        return frames.stream().flatMap(f -> f.events().stream()).filter(e -> e.type() == type).count();
    }
}
