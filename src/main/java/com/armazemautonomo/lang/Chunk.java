package com.armazemautonomo.lang;

import java.util.ArrayList;
import java.util.List;

/**
 * Sequência de instruções de uma função (ou do programa principal) e sua tabela de constantes.
 */
public final class Chunk {

    private final List<Instr> code = new ArrayList<>();
    private final List<Object> constants = new ArrayList<>();

    int emit(OpCode op, int a, int b, int line) {
        code.add(new Instr(op, a, b, line));
        return code.size() - 1;
    }

    void patchJump(int index, int target) {
        Instr old = code.get(index);
        code.set(index, new Instr(old.op(), target, old.b(), old.line()));
    }

    int addConstant(Object value) {
        int existing = constants.indexOf(value);
        if (existing >= 0) {
            return existing;
        }
        constants.add(value);
        return constants.size() - 1;
    }

    int size() {
        return code.size();
    }

    public Instr at(int index) {
        return code.get(index);
    }

    public Object constant(int index) {
        return constants.get(index);
    }

    public List<Instr> code() {
        return List.copyOf(code);
    }

    public String disassemble() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < code.size(); i++) {
            sb.append("%04d  %s%n".formatted(i, code.get(i)));
        }
        return sb.toString();
    }
}
