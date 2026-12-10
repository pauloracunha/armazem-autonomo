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

    /** Chama a função de nome {@code constants[a]} com {@code b} argumentos. */
    CALL,
    RETURN,
    HALT
}
