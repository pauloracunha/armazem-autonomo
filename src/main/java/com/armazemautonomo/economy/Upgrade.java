package com.armazemautonomo.economy;

import java.util.List;

/**
 * Nó da árvore de melhorias, comprado com o dinheiro ganho nos turnos.
 *
 * @param requires ids que precisam ter sido comprados antes
 */
public record Upgrade(String id, Category category, String name, String description, long cost, List<String> requires) {

    public enum Category {
        FROTA("Frota"),
        GALPAO("Galpão"),
        PRODUTOS("Linhas de produto"),
        OPERACAO("Operação"),
        MODULOS("Módulos dos robôs");

        private final String label;

        Category(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }
}
