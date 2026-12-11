package com.armazemautonomo.sim;

import java.util.Arrays;
import java.util.Collection;
import java.util.Optional;

/**
 * Regra extra que o jogador liga ao abrir uma filial: um problema novo de programação em troca de um bônus
 * permanente no faturamento daquela filial. Os bônus se somam.
 */
public enum Mutator {
    ONE_WAY("mao-unica", "Mão única", 15,
            "Linhas pares só andam para leste e ímpares só para oeste; norte e sul continuam livres. "
                    + "path_dir, can_move e nearest_x/y já respeitam o sentido."),
    BREAKDOWN("quebra", "Quebra", 20,
            "De vez em quando um robô entra em pane: move, pick e drop falham até ele chamar repair() 3 vezes. "
                    + "Libera broken() e repair()."),
    COMPOSITE("composto", "Pedido composto", 25,
            "Alguns pedidos pedem 2 ou 3 unidades e só pagam quando a última chega (valor multiplicado pela "
                    + "quantidade). Libera order_qty(i)."),
    SHARED_STOCK("estoque-compartilhado", "Estoque compartilhado", 20,
            "Todas as estantes do mesmo produto dividem um só estoque, com metade da capacidade somada: "
                    + "ir à estante mais perto não garante achar o item."),
    NOISE("ruido", "Ruído", 15,
            "Piso escorregadio: 10% dos movimentos falham sem bater (evento SLIP) e o robô precisa tentar de novo.");

    private final String id;
    private final String label;
    private final int bonusPercent;
    private final String description;

    Mutator(String id, String label, int bonusPercent, String description) {
        this.id = id;
        this.label = label;
        this.bonusPercent = bonusPercent;
        this.description = description;
    }

    public String id() {
        return id;
    }

    public String label() {
        return label;
    }

    public int bonusPercent() {
        return bonusPercent;
    }

    public String description() {
        return description;
    }

    public static Optional<Mutator> find(String id) {
        return Arrays.stream(values()).filter(m -> m.id.equals(id)).findFirst();
    }

    /** Soma dos bônus, em %. */
    public static int bonusOf(Collection<Mutator> mutators) {
        return mutators.stream().mapToInt(Mutator::bonusPercent).sum();
    }
}
