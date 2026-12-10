package com.armazemautonomo.lang;

public record Instr(OpCode op, int a, int b, int line) {

    @Override
    public String toString() {
        return "%-22s %4d %4d   ; linha %d".formatted(op, a, b, line);
    }
}
