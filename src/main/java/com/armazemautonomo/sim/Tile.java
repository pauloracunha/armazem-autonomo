package com.armazemautonomo.sim;

public enum Tile {
    WALL,
    FLOOR,
    /** Doca de expedição: onde os pedidos são entregues com {@code drop()}. */
    DOCK,
    /** Prateleira: o robô em cima dela pega o item com {@code pick()}. Estoque infinito. */
    SHELF;

    public boolean walkable() {
        return this != WALL;
    }
}
