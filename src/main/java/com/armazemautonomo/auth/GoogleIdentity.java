package com.armazemautonomo.auth;

/**
 * Conta Google já verificada.
 *
 * @param sub   id estável da conta (o e-mail pode mudar; o sub não)
 * @param email e-mail da conta, só para mostrar quem entrou
 * @param name  nome de exibição (pode ser nulo)
 */
public record GoogleIdentity(String sub, String email, String name) { }
