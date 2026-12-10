package com.armazemautonomo.lang;

/**
 * Erro detectado antes da execução (léxico, sintaxe ou validação de chamadas).
 */
public class CompileException extends RuntimeException {

    private final int line;
    private final int column;

    public CompileException(String message, int line, int column) {
        super(message);
        this.line = line;
        this.column = column;
    }

    public int line() {
        return line;
    }

    public int column() {
        return column;
    }
}
