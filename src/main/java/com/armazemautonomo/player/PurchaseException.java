package com.armazemautonomo.player;

/** Compra recusada: já comprado, requisito faltando ou saldo insuficiente. */
public class PurchaseException extends RuntimeException {
    public PurchaseException(String message) {
        super(message);
    }
}
