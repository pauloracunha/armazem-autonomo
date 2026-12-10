package com.armazemautonomo.player;

public class PlayerNotFoundException extends RuntimeException {
    public PlayerNotFoundException() {
        super("Jogador não encontrado. Comece um novo jogo.");
    }
}
