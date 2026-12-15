package com.armazemautonomo.auth;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;
import java.util.UUID;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Google de mentira: o "ID token" {@code ok:<sub>} vale para a conta {@code <sub>}; o resto é inválido. */
@TestConfiguration
public class FakeGoogle {

    @Bean
    @Primary
    GoogleTokenVerifier fakeGoogleVerifier() {
        return new GoogleTokenVerifier() {
            @Override
            public String clientId() {
                return "cliente-de-teste.apps.googleusercontent.com";
            }

            @Override
            public Optional<GoogleIdentity> verify(String idToken) {
                if (idToken == null || !idToken.startsWith("ok:")) return Optional.empty();
                String sub = idToken.substring(3);
                return Optional.of(new GoogleIdentity(sub, sub + "@exemplo.com", "Jogador " + sub));
            }
        };
    }

    /** Entra com uma conta Google nova e devolve o token de sessão do jogador criado. */
    public static String newPlayer(MockMvc mvc) throws Exception {
        String body = mvc.perform(post("/api/auth/google").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"credential\":\"ok:" + UUID.randomUUID() + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return com.jayway.jsonpath.JsonPath.read(body, "$.token");
    }

    /** O jogador dono do token de sessão. */
    public static UUID playerOf(PlayerSessionRepository sessions, String token) {
        return sessions.findById(AuthService.hash(token)).orElseThrow().getPlayerId();
    }
}
