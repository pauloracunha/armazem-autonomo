package com.armazemautonomo.auth;

import java.util.Optional;

/** Valida o ID token que o botão "Entrar com Google" devolve ao navegador. */
public interface GoogleTokenVerifier {

    /** O ID do cliente OAuth configurado, ou nulo se o login com Google estiver desligado. */
    String clientId();

    /** A conta do token, se ele for válido (assinatura do Google, emitido para este cliente, não vencido). */
    Optional<GoogleIdentity> verify(String idToken);
}
