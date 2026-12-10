package com.armazemautonomo.lang;

import java.util.Map;

/**
 * Resultado da compilação: código principal, funções do usuário e métrica de tamanho.
 *
 * @param tokenCount quantidade de tokens do código (sem comentários), usada como "tamanho do código" no ranking
 */
public record Program(Chunk main, Map<String, Function> functions, int tokenCount) {

    public record Function(String name, int arity, int localCount, Chunk chunk) { }
}
