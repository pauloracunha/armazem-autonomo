package com.armazemautonomo.auth;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class GoogleApiTokenVerifierTest {

    @Test
    void semIdDeClienteOLoginFicaDesligado() {
        GoogleApiTokenVerifier verifier = new GoogleApiTokenVerifier("  ");
        assertThat(verifier.clientId()).isNull();
        assertThat(verifier.verify("qualquer.coisa.aqui")).isEmpty();
    }

    @Test
    void tokenQueNaoEJwtERecusadoSemIrAoGoogle() {
        GoogleApiTokenVerifier verifier = new GoogleApiTokenVerifier("cliente.apps.googleusercontent.com");
        assertThat(verifier.clientId()).isEqualTo("cliente.apps.googleusercontent.com");
        assertThat(verifier.verify("nao-e-jwt")).isEmpty();
        assertThat(verifier.verify("")).isEmpty();
    }
}
