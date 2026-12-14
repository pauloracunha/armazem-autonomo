package com.armazemautonomo.auth;

import com.armazemautonomo.player.PlayerRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class AuthControllerTest {

    /** Google de mentira: o "ID token" {@code ok:<sub>} vale para a conta {@code <sub>}; o resto é inválido. */
    @TestConfiguration
    static class FakeGoogle {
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
    }

    @Autowired
    MockMvc mvc;

    @Autowired
    PlayerRepository players;

    @Autowired
    PlayerSessionRepository sessions;

    String sub;

    @BeforeEach
    void contaNova() {
        sub = UUID.randomUUID().toString();
    }

    private String guest() throws Exception {
        String body = mvc.perform(post("/api/players")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.account.guest").value(true))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.token");
    }

    private MockHttpServletRequestBuilder login(String credential, String current) {
        var request = post("/api/auth/google").contentType(MediaType.APPLICATION_JSON)
                .content("{\"credential\":\"" + credential + "\"}");
        return current == null ? request : request.header("X-Player-Token", current);
    }

    private String token(MockHttpServletRequestBuilder request, String outcome) throws Exception {
        String body = mvc.perform(request).andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value(outcome))
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.token");
    }

    @Test
    void configMostraOIdDoCliente() throws Exception {
        mvc.perform(get("/api/auth/config"))
                .andExpect(jsonPath("$.googleClientId").value("cliente-de-teste.apps.googleusercontent.com"));
    }

    @Test
    void convidadoQueEntraComGoogleLevaOProgressoParaAConta() throws Exception {
        String guest = guest();
        mvc.perform(post("/api/players/me/away").header("X-Player-Token", guest)).andExpect(status().isOk());
        String session = token(login("ok:" + sub, guest), "LINKED");

        mvc.perform(get("/api/players/me").header("X-Player-Token", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").doesNotExist())
                .andExpect(jsonPath("$.account.guest").value(false))
                .andExpect(jsonPath("$.account.name").value("Jogador " + sub))
                .andExpect(jsonPath("$.account.email").value(sub + "@exemplo.com"));
        assertThat(players.findByGoogleSub(sub)).get().extracting(p -> p.getId().toString()).isEqualTo(guest);
        // o id deixou de ser senha: agora só com o Google
        mvc.perform(get("/api/players/me").header("X-Player-Token", guest))
                .andExpect(status().isUnauthorized());
        // o banco guarda o hash, não o token
        assertThat(sessions.findById(session)).isEmpty();
        assertThat(sessions.findById(AuthService.hash(session))).isPresent();
    }

    @Test
    void contaQueJaTemArmazemAbreODelaEDeixaOConvidado() throws Exception {
        String first = token(login("ok:" + sub, null), "CREATED");
        String owner = JsonPath.read(mvc.perform(get("/api/players/me").header("X-Player-Token", first))
                .andReturn().getResponse().getContentAsString(), "$.account.email");
        assertThat(owner).isEqualTo(sub + "@exemplo.com");

        String otherGuest = guest();
        mvc.perform(login("ok:" + sub, otherGuest)).andExpect(status().isOk())
                .andExpect(jsonPath("$.outcome").value("RETURNING"))
                .andExpect(jsonPath("$.guestLeftBehind").value(true));
        // o convidado continua convidado
        mvc.perform(get("/api/players/me").header("X-Player-Token", otherGuest))
                .andExpect(jsonPath("$.account.guest").value(true));
    }

    @Test
    void duasSessoesDaMesmaContaESairEncerraSoADesteNavegador() throws Exception {
        String a = token(login("ok:" + sub, null), "CREATED");
        String b = token(login("ok:" + sub, null), "RETURNING");
        mvc.perform(post("/api/auth/logout").header("X-Player-Token", a)).andExpect(status().isNoContent());
        mvc.perform(get("/api/players/me").header("X-Player-Token", a)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/players/me").header("X-Player-Token", b)).andExpect(status().isOk());
    }

    @Test
    void credencialInvalidaNaoEntra() throws Exception {
        mvc.perform(login("forjado", null)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Não foi possível confirmar o login do Google. Tente de novo."));
        mvc.perform(post("/api/auth/google").contentType(MediaType.APPLICATION_JSON).content("{\"credential\":\"\"}"))
                .andExpect(status().isBadRequest());
    }
}
