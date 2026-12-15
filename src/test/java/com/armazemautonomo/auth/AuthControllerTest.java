package com.armazemautonomo.auth;

import com.armazemautonomo.player.PlayerRepository;
import com.armazemautonomo.player.PlayerService;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Import(FakeGoogle.class)
class AuthControllerTest {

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

    @Autowired
    PlayerService playerService;

    @Autowired
    Housekeeping housekeeping;

    /** Convidado de antes do login obrigatório: o navegador guarda o id dele como token. */
    private String guest() {
        return playerService.create().getId().toString();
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
    void semLoginNaoJoga() throws Exception {
        mvc.perform(post("/api/players")).andExpect(status().is4xxClientError());
        mvc.perform(get("/api/players/me")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("Entre com o Google para jogar."));
        mvc.perform(get("/api/players/me").header("X-Player-Token", guest())).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail", containsString("vai junto para a sua conta")));
        mvc.perform(get("/api/players/me").header("X-Player-Token", UUID.randomUUID().toString()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void convidadoQueEntraComGoogleLevaOProgressoParaAConta() throws Exception {
        String guest = guest();
        String session = token(login("ok:" + sub, guest), "LINKED");

        mvc.perform(get("/api/players/me").header("X-Player-Token", session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").doesNotExist())
                .andExpect(jsonPath("$.account.name").value("Jogador " + sub))
                .andExpect(jsonPath("$.account.email").value(sub + "@exemplo.com"));
        assertThat(players.findByGoogleSub(sub)).get().extracting(p -> p.getId().toString()).isEqualTo(guest);
        // o id continua sem abrir o jogo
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
        // o convidado continua convidado, à espera de outra conta
        assertThat(players.findById(UUID.fromString(otherGuest))).get().matches(p -> p.isGuest());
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

    private void lastUsed(String token, Instant at) {
        PlayerSession session = sessions.findById(AuthService.hash(token)).orElseThrow();
        session.touch(at);
        sessions.save(session);
    }

    @Test
    void sessaoParadaAlemDoPrazoExpiraEOUsoRenovaOPrazo() throws Exception {
        String old = token(login("ok:" + sub, null), "CREATED");
        lastUsed(old, Instant.now().minus(Duration.ofDays(61)));
        mvc.perform(get("/api/players/me").header("X-Player-Token", old))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail", containsString("expirou")));
        assertThat(sessions.findById(AuthService.hash(old))).isEmpty();

        String fresh = token(login("ok:" + sub, null), "RETURNING");
        Instant twoHoursAgo = Instant.now().minus(Duration.ofHours(2));
        lastUsed(fresh, twoHoursAgo);
        mvc.perform(get("/api/players/me").header("X-Player-Token", fresh)).andExpect(status().isOk());
        assertThat(sessions.findById(AuthService.hash(fresh))).get()
                .extracting(PlayerSession::getLastUsedAt).matches(t -> t.isAfter(twoHoursAgo.plusSeconds(3600)));
    }

    @Test
    void faxinaApagaSessoesVencidasEConvidadosParados() throws Exception {
        String expired = token(login("ok:" + sub, null), "CREATED");
        lastUsed(expired, Instant.now().minus(Duration.ofDays(90)));
        var idle = playerService.create();
        idle.touch(Instant.now().minus(Duration.ofDays(200)));
        players.save(idle);
        String recent = guest();
        var idleLinked = players.findByGoogleSub(sub).orElseThrow();
        idleLinked.touch(Instant.now().minus(Duration.ofDays(400)));
        players.save(idleLinked);

        housekeeping.run();

        assertThat(sessions.findById(AuthService.hash(expired))).isEmpty();
        assertThat(players.findById(idle.getId())).isEmpty();
        assertThat(players.findById(UUID.fromString(recent))).isPresent();
        // conta Google nunca é apagada pela faxina, por mais parada que esteja
        assertThat(players.findById(idleLinked.getId())).isPresent();
    }

    @Test
    void excluirContaApagaOJogadorESuasSessoes() throws Exception {
        String session = token(login("ok:" + sub, null), "CREATED");
        UUID id = players.findByGoogleSub(sub).orElseThrow().getId();
        mvc.perform(post("/api/players/me/away").header("X-Player-Token", session)).andExpect(status().isOk());
        mvc.perform(delete("/api/players/me").header("X-Player-Token", session)).andExpect(status().isNoContent());
        assertThat(players.findById(id)).isEmpty();
        assertThat(sessions.findById(AuthService.hash(session))).isEmpty();
        mvc.perform(get("/api/players/me").header("X-Player-Token", session)).andExpect(status().isUnauthorized());
        // a mesma conta Google pode começar de novo
        token(login("ok:" + sub, null), "CREATED");
    }
}
