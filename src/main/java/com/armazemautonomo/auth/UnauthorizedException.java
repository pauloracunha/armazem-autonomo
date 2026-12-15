package com.armazemautonomo.auth;

/** Sem sessão válida: o cliente precisa entrar de novo (401). */
public class UnauthorizedException extends RuntimeException {

    public UnauthorizedException(String message) {
        super(message);
    }
}
