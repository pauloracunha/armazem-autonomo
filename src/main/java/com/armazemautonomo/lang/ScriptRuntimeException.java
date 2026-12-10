package com.armazemautonomo.lang;

/**
 * Erro durante a execução do script de um robô.
 */
public class ScriptRuntimeException extends RuntimeException {

    private final int line;

    public ScriptRuntimeException(String message, int line) {
        super(message);
        this.line = line;
    }

    public int line() {
        return line;
    }
}
