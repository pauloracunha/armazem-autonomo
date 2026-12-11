package com.armazemautonomo.economy;

import java.util.List;

/**
 * Nó da árvore de melhorias, comprado com o dinheiro ganho nos turnos.
 *
 * @param cost       preço (nas repetíveis, o preço do primeiro nível)
 * @param requires   ids que precisam ter sido comprados antes
 * @param repeatable pode ser comprada de novo para sempre; cada nível custa {@code growth}× o anterior
 * @param growth     fator de crescimento do preço por nível (só nas repetíveis)
 */
public record Upgrade(String id, Category category, String name, String description, long cost, List<String> requires,
                      boolean repeatable, double growth) {

    /** Crescimento padrão do preço de cada nível de uma melhoria repetível. */
    public static final double GROWTH = 1.15;

    public Upgrade(String id, Category category, String name, String description, long cost, List<String> requires) {
        this(id, category, name, description, cost, requires, false, 1);
    }

    /** Preço do próximo nível, tendo {@code level} níveis comprados: custo × crescimento^nível. */
    public long costAt(int level) {
        return repeatable ? Math.round(cost * Math.pow(growth, level)) : cost;
    }

    public enum Category {
        FROTA("Frota"),
        GALPAO("Galpão"),
        PRODUTOS("Linhas de produto"),
        OPERACAO("Operação"),
        MODULOS("Módulos dos robôs"),
        CONTINUAS("Melhorias contínuas");

        private final String label;

        Category(String label) {
            this.label = label;
        }

        public String label() {
            return label;
        }
    }
}
