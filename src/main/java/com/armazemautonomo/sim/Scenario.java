package com.armazemautonomo.sim;

import java.util.Comparator;
import java.util.List;

/**
 * Um turno a simular: planta, pedidos (com chegada, prazo e valor) e duração.
 */
public record Scenario(Floor floor, List<Order> orders, int maxTicks, Rules rules) {

    /**
     * Regras do cenário: facilidades dos primeiros contratos e mecânicas do turno livre.
     *
     * @param startHolding   item que os robôs já carregam no início (ou nulo)
     * @param autoDeliver    entrega sozinho ao pisar na doca carregando um item pedido
     * @param earlyBonus     paga {@link #EARLY_BONUS_TICKS} por tick que sobrar quando tudo for entregue (turno livre)
     * @param stockCapacity  unidades em cada estante no início (0 = estoque infinito)
     * @param restockTicks   a cada tantos ticks, cada estante abaixo da capacidade recebe 1 unidade
     * @param carryCapacity  quantos itens um robô carrega ao mesmo tempo
     * @param latePercent    quanto do valor uma entrega atrasada paga
     * @param expressPercent bônus de entrega expressa, em % do valor
     */
    public record Rules(String startHolding, boolean autoDeliver, boolean earlyBonus, int stockCapacity,
                        int restockTicks, int carryCapacity, int latePercent, int expressPercent) {
        public static final Rules NORMAL = new Rules(null, false, false);
        public static final Rules SHIFT = new Rules(null, false, true);

        public Rules(String startHolding, boolean autoDeliver) {
            this(startHolding, autoDeliver, false);
        }

        public Rules(String startHolding, boolean autoDeliver, boolean earlyBonus) {
            this(startHolding, autoDeliver, earlyBonus, 0, 0, 1, 50, 50);
        }

        public Rules {
            if (stockCapacity < 0 || carryCapacity < 1 || (stockCapacity > 0 && restockTicks <= 0)) {
                throw new IllegalArgumentException("Regras inválidas");
            }
        }

        public boolean limitedStock() {
            return stockCapacity > 0;
        }
    }

    /** Bônus de turno completo: $1 a cada tantos ticks que sobraram. */
    public static final int EARLY_BONUS_TICKS = 2;

    public Scenario(Floor floor, List<Order> orders, int maxTicks) {
        this(floor, orders, maxTicks, Rules.NORMAL);
    }

    /**
     * @param arrival  tick em que o pedido aparece para os robôs
     * @param deadline último tick para entregar com valor cheio; depois disso paga uma parte (regras)
     * @param value    valor pago pela entrega no prazo
     */
    public record Order(String item, int arrival, int deadline, int value) {

        /** No prazo paga o valor cheio; atrasado, {@code latePercent}% dele. */
        public int payment(int deliveredAt, int latePercent) {
            return deliveredAt <= deadline ? value : value * latePercent / 100;
        }

        /** Entrega expressa: até a metade do prazo paga {@code expressPercent}% a mais. */
        public int expressBonus(int deliveredAt, int expressPercent) {
            return deliveredAt <= arrival + (deadline - arrival) / 2 ? value * expressPercent / 100 : 0;
        }
    }

    public Scenario {
        if (maxTicks <= 0) {
            throw new IllegalArgumentException("maxTicks deve ser positivo");
        }
        for (Order o : orders) {
            if (o.arrival() < 0 || o.deadline() < o.arrival() || o.value() < 0) {
                throw new IllegalArgumentException("Pedido inválido: " + o);
            }
            if (!floor.shelves().containsValue(o.item())) {
                throw new IllegalArgumentException("Pedido de '" + o.item() + "' sem estante na planta");
            }
        }
        orders = orders.stream().sorted(Comparator.comparingInt(Order::arrival)).toList();
        rules = rules == null ? Rules.NORMAL : rules;
    }
}
