package com.armazemautonomo.player;

/** Ação fora da ordem do jogo (ex.: turno livre antes de concluir o contrato que o libera). */
public class GameRuleException extends RuntimeException {
    public GameRuleException(String message) {
        super(message);
    }
}
