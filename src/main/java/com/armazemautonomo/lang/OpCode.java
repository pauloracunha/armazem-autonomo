package com.armazemautonomo.lang;

/**
 * Instruções da máquina virtual de pilha. O operando {@code a} de {@link Instr} depende da instrução.
 */
public enum OpCode {
    /** Empilha {@code constants[a]}. */
    CONST,
    NIL,
    TRUE,
    FALSE,
    POP,

    /** Empilha o local do slot {@code a}. */
    LOAD_LOCAL,
    /** Desempilha e guarda no slot {@code a}. */
    STORE_LOCAL,
    /** Empilha a global de nome {@code constants[a]}. */
    LOAD_GLOBAL,
    /** Desempilha e atualiza a global existente de nome {@code constants[a]}. */
    STORE_GLOBAL,
    /** Desempilha e cria (ou redefine) a global de nome {@code constants[a]}. */
    DEFINE_GLOBAL,

    ADD, SUB, MUL, DIV, MOD, NEG,
    EQ, NE, LT, LE, GT, GE, NOT,

    /** Salta para {@code a}. */
    JUMP,
    /** Desempilha; salta para {@code a} se for falso. */
    JUMP_IF_FALSE,
    /** Se o topo for falso salta para {@code a} mantendo-o; senão desempilha (usado por {@code and}). */
    JUMP_IF_FALSE_OR_POP,
    /** Se o topo for verdadeiro salta para {@code a} mantendo-o; senão desempilha (usado por {@code or}). */
    JUMP_IF_TRUE_OR_POP,

    /** Desempilha {@code a} valores e empilha uma lista com eles. */
    BUILD_LIST,
    /** Desempilha índice e lista; empilha o item. */
    INDEX,
    /** Desempilha valor, índice e lista; troca o item da lista. */
    SET_INDEX,
    /** Confere que o topo é uma lista e empilha a posição 0: o estado do {@code for} fica na pilha. */
    FOR_LIST_PREP,
    /**
     * Com {@code [lista, i]} no topo: se ainda há item, avança i e empilha o item; senão salta para {@code a}
     * (o código de lá desempilha o estado).
     */
    FOR_LIST_NEXT,
    /** Confere que {@code [início, fim]} no topo são números. */
    FOR_RANGE_PREP,
    /** Com {@code [atual, fim]} no topo: se atual &lt; fim, empilha atual e avança; senão salta para {@code a}. */
    FOR_RANGE_NEXT,

    /** Chama a função de nome {@code constants[a]} com {@code b} argumentos. */
    CALL,
    RETURN,
    HALT
}
