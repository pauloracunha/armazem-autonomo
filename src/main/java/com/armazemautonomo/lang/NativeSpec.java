package com.armazemautonomo.lang;

/**
 * Função fornecida pelo jogo.
 *
 * @param action        {@code true} se a função gasta um tick (mover, pegar...). A VM pausa ao chamá-la
 *                      e só continua quando o simulador devolve o resultado via {@link Vm#resume(Object)}.
 * @param lockedMessage se não for nulo, a função existe mas ainda não foi liberada para este jogador;
 *                      o compilador recusa a chamada com esta mensagem
 */
public record NativeSpec(String name, int arity, boolean action, String lockedMessage) {

    public NativeSpec(String name, int arity, boolean action) {
        this(name, arity, action, null);
    }

    public NativeSpec locked(String message) {
        return new NativeSpec(name, arity, action, message);
    }
}
