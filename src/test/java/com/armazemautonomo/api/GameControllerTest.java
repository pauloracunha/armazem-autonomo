package com.armazemautonomo.api;

import com.armazemautonomo.economy.CurriculumTest;
import com.armazemautonomo.player.Player;
import com.armazemautonomo.player.PlayerRepository;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import tools.jackson.databind.json.JsonMapper;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.greaterThan;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@org.springframework.context.annotation.Import(com.armazemautonomo.auth.FakeGoogle.class)
class GameControllerTest {

    /** Relógio fixo: o desafio do dia sai sempre o mesmo (14/12/2026, sem mutador). */
    @org.springframework.boot.test.context.TestConfiguration
    static class FixedClock {
        @org.springframework.context.annotation.Bean
        @org.springframework.context.annotation.Primary
        java.time.Clock fixedClock() {
            return java.time.Clock.fixed(java.time.Instant.parse("2026-12-14T12:00:00Z"), java.time.ZoneOffset.UTC);
        }
    }

    @Autowired
    java.time.Clock clock;

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** Turno livre com o que se sabe no contrato de repetição: buscar a caixa em loop, sem if. */
    private static final String FREE_LOOP = """
            while true do
              move(north) move(north) move(north)
              pick()
              move(south) move(south) move(south)
              move(west)
              drop()
              move(east)
            end
            """;

    @Autowired
    MockMvc mvc;

    @Autowired
    PlayerRepository players;

    @Autowired
    com.armazemautonomo.auth.PlayerSessionRepository sessions;

    @Autowired
    org.springframework.jdbc.core.JdbcTemplate jdbc;

    String token;

    /** Id do jogador da sessão {@link #token}. */
    UUID playerId;

    @BeforeEach
    void novoJogador() throws Exception {
        token = com.armazemautonomo.auth.FakeGoogle.newPlayer(mvc);
        playerId = com.armazemautonomo.auth.FakeGoogle.playerOf(sessions, token);
        mvc.perform(get("/api/players/me").header("X-Player-Token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.money").value(0))
                .andExpect(jsonPath("$.contract.id").value("c01"))
                .andExpect(jsonPath("$.contract.unlocks[0]").value("move"))
                .andExpect(jsonPath("$.freeShifts").value(false))
                .andExpect(jsonPath("$.commonTab").value(false))
                .andExpect(jsonPath("$.contractRobots.length()").value(1))
                .andExpect(jsonPath("$.robotScripts.length()").value(0))
                .andExpect(jsonPath("$.starterRobot", containsString("while true do")))
                .andExpect(jsonPath("$.starterRobot", org.hamcrest.Matchers.not(containsString("let "))));
    }

    ResultActions play(String common, List<String> robots, String mode) throws Exception {
        Map<String, Object> body = new HashMap<>();
        body.put("code", common);
        body.put("robots", robots);
        if (mode != null) {
            body.put("mode", mode);
        }
        return mvc.perform(post("/api/players/me/shifts").header("X-Player-Token", token)
                .contentType(MediaType.APPLICATION_JSON).content(JSON.writeValueAsString(body)));
    }

    void completeUpTo(String lastId) throws Exception {
        for (var c : com.armazemautonomo.economy.Curriculum.all()) {
            String id = c.id();
            List<String> sol = CurriculumTest.solution(id);
            play(sol.getFirst(), sol.subList(1, sol.size()), null)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.contract").value(id))
                    .andExpect(jsonPath("$.completed").value(true));
            if (id.equals(lastId)) return;
        }
        throw new AssertionError(lastId);
    }

    @Test
    void treinoExigePrimeiroCapituloENaoPagaNemAvanca() throws Exception {
        var body = JSON.writeValueAsString(Map.of("code", "", "robots", List.of(CurriculumTest.solution("c06").get(1)),
                "mode", "CONTRACT", "practice", true));
        mvc.perform(post("/api/players/me/shifts").header("X-Player-Token", token)
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isConflict());
        completeUpTo("c05");
        mvc.perform(post("/api/players/me/shifts").header("X-Player-Token", token)
                .contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk()).andExpect(jsonPath("$.completed").value(true))
                .andExpect(jsonPath("$.earnings").value(0));
        mvc.perform(get("/api/players/me").header("X-Player-Token", token))
                .andExpect(jsonPath("$.money").value(30))
                .andExpect(jsonPath("$.contract.number").value(6));
    }

    @Test
    void capitulo8EmprestaAReservaSoNosContratosDele() throws Exception {
        completeUpTo("c47");
        mvc.perform(get("/api/players/me").header("X-Player-Token", token))
                .andExpect(jsonPath("$.contract.id").value("c48"))
                .andExpect(jsonPath("$.contract.modules[0]").value("despacho"))
                .andExpect(jsonPath("$.stats.modules.length()").value(0));
        for (String id : List.of("c48", "c49")) {
            List<String> sol = CurriculumTest.solution(id);
            play(sol.getFirst(), sol.subList(1, sol.size()), "CONTRACT")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.contract").value(id))
                    .andExpect(jsonPath("$.completed").value(true));
            // no turno livre a reserva continua dependendo da compra
            play("", List.of("print(claimed(0))"), "FREE")
                    .andExpect(status().is4xxClientError())
                    .andExpect(jsonPath("$.detail", containsString("Central de despacho")));
        }
        mvc.perform(get("/api/players/me").header("X-Player-Token", token))
                .andExpect(jsonPath("$.contract.id").value("c50"))
                .andExpect(jsonPath("$.contract.modules.length()").value(0));
    }

    @Test
    void palavraGuardadaContinuaValendoNoTurnoLivre() throws Exception {
        completeUpTo("c46");
        String usaPop = "let xs = [] push(xs, 1) print(pop(xs)) wait()";
        play("", List.of(usaPop), "FREE")
                .andExpect(status().is4xxClientError())
                .andExpect(jsonPath("$.detail", containsString("contrato 53")));
        // o que a V19 faz com quem já tinha chegado ao c46
        jdbc.update("insert into player_kept_words (player_id, word) values (?, 'pop')", playerId);
        play("", List.of(usaPop), "FREE").andExpect(status().isOk());
        mvc.perform(get("/api/players/me").header("X-Player-Token", token))
                .andExpect(jsonPath("$.syllabus[?(@.word == 'pop')].learned").value(true))
                .andExpect(jsonPath("$.syllabus[?(@.word == 'remove')].learned").value(false));
    }

    @Test
    void ultimosCapitulosDaoAsMedalhasEEncerramATrilha() throws Exception {
        completeUpTo("c55");
        mvc.perform(get("/api/players/me").header("X-Player-Token", token))
                .andExpect(jsonPath("$.contract.id").value("c56"))
                .andExpect(jsonPath("$.contracts[?(@.id == 'c55')].badge").value("Analista"));
        for (String id : List.of("c56", "c57", "c58", "c59", "c60")) {
            List<String> sol = CurriculumTest.solution(id);
            play(sol.getFirst(), sol.subList(1, sol.size()), "CONTRACT")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.contract").value(id))
                    .andExpect(jsonPath("$.completed").value(true));
        }
        mvc.perform(get("/api/players/me").header("X-Player-Token", token))
                .andExpect(jsonPath("$.contract").doesNotExist())
                .andExpect(jsonPath("$.contracts.length()").value(60))
                .andExpect(jsonPath("$.contracts[?(@.id == 'c60')].badge").value("Mestre de rotas"));
    }

    @Test
    void primeiroContratoPagaEEnsinaOProximo() throws Exception {
        play("", List.of("move(east)\nmove(east)"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.completed").value(false))
                .andExpect(jsonPath("$.earnings").value(0));
        play("", List.of("move(east)\nmove(east)\nmove(east)\nmove(east)"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("CONTRACT"))
                .andExpect(jsonPath("$.completed").value(true))
                .andExpect(jsonPath("$.earnings").value(5))
                .andExpect(jsonPath("$.balance").value(5));
        mvc.perform(get("/api/players/me").header("X-Player-Token", token))
                .andExpect(jsonPath("$.contract.id").value("c02"))
                .andExpect(jsonPath("$.contracts[0].done").value(true))
                .andExpect(jsonPath("$.syllabus[?(@.word == 'pick')].learned").value(true))
                .andExpect(jsonPath("$.syllabus[?(@.word == 'drop')].learned").value(false));
    }

    @Test
    void oQueNaoFoiEnsinadoNaoCompila() throws Exception {
        play("", List.of("move(east)\nif true then move(east) end"), null)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail", containsString("'if' ainda não foi ensinado")))
                .andExpect(jsonPath("$.scope").value("ROBOT"))
                .andExpect(jsonPath("$.line").value(2));
        play("", List.of("pick()"), null)
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.detail", containsString("contrato 2")));
    }

    @Test
    void turnoLivreSoDepoisDoContratoDeRepeticao() throws Exception {
        play("", List.of("move(east)"), "FREE")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("Rota circular")));
    }

    @Test
    void depoisDaRepeticaoTurnoLivrePagaEArvoreLibera() throws Exception {
        completeUpTo("c20");
        mvc.perform(get("/api/players/me").header("X-Player-Token", token))
                .andExpect(jsonPath("$.freeShifts").value(true))
                .andExpect(jsonPath("$.money").value(180))
                .andExpect(jsonPath("$.contract.id").value("c21"));

        for (int i = 1; i <= 2; i++) {
            play("", List.of(FREE_LOOP), "FREE")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.mode").value("FREE"))
                    .andExpect(jsonPath("$.number").value(i))
                    .andExpect(jsonPath("$.earnings", greaterThan(0)))
                    .andExpect(jsonPath("$.goal.text").isString())
                    .andExpect(jsonPath("$.goal.reward", greaterThan(0)))
                    .andExpect(jsonPath("$.xp", greaterThan(0)))
                    // o 1º turno ainda é nível 1 (sem bônus); medalhas dão XP e podem subir o nível para o 2º
                    .andExpect(jsonPath("$.bonus", i == 1 ? org.hamcrest.Matchers.is(0) : org.hamcrest.Matchers.greaterThanOrEqualTo(0)))
                    .andExpect(jsonPath("$.levelBefore", i == 1 ? org.hamcrest.Matchers.is(1) : org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
                    .andExpect(jsonPath("$.grade").isString())
                    .andExpect(jsonPath("$.orders[0].golden").isBoolean());
        }
        mvc.perform(get("/api/players/me").header("X-Player-Token", token))
                .andExpect(jsonPath("$.reputation.level", org.hamcrest.Matchers.greaterThanOrEqualTo(1)))
                .andExpect(jsonPath("$.reputation.xp", greaterThan(0)))
                .andExpect(jsonPath("$.history[0].grade").isString());

        mvc.perform(post("/api/players/me/upgrades/robo-2").header("X-Player-Token", token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("Contrato 45")));
        mvc.perform(post("/api/players/me/upgrades/turno-longo").header("X-Player-Token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stats.maxTicks").value(200))
                .andExpect(jsonPath("$.history.length()").value(2));
    }

    @Test
    void melhoriaContinuaSobeDeNivelEFicaMaisCara() throws Exception {
        UUID id = playerId;
        Player player = players.findById(id).orElseThrow();
        player.earn(1000);
        player.buy("turno-longo", 0);
        players.save(player);

        mvc.perform(get("/api/players/me").header("X-Player-Token", token))
                .andExpect(jsonPath("$.upgrades[?(@.id == 'prazo-plus')].cost").value(200))
                .andExpect(jsonPath("$.upgrades[?(@.id == 'prazo-plus')].repeatable").value(true));
        mvc.perform(post("/api/players/me/upgrades/prazo-plus").header("X-Player-Token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.money").value(800))
                .andExpect(jsonPath("$.upgrades[?(@.id == 'prazo-plus')].level").value(1))
                .andExpect(jsonPath("$.upgrades[?(@.id == 'prazo-plus')].owned").value(false))
                .andExpect(jsonPath("$.upgrades[?(@.id == 'prazo-plus')].cost").value(230));
        mvc.perform(post("/api/players/me/upgrades/prazo-plus").header("X-Player-Token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.money").value(570))
                .andExpect(jsonPath("$.upgrades[?(@.id == 'prazo-plus')].level").value(2));
        mvc.perform(post("/api/players/me/upgrades/estoque-plus").header("X-Player-Token", token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("Estoque reforçado")));
    }

    @Test
    void roboExtraPrecisaDeVagaNoGalpao() throws Exception {
        Player player = players.findById(playerId).orElseThrow();
        player.earn(100_000);
        for (String id : List.of("galpao-2", "galpao-3", "robo-2", "robo-3", "robo-4", "estantes-1", "estantes-2")) {
            player.buy(id, 0);
        }
        players.save(player);
        mvc.perform(post("/api/players/me/upgrades/robo-plus").header("X-Player-Token", token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("Expansão do galpão")));
        mvc.perform(post("/api/players/me/upgrades/galpao-plus").header("X-Player-Token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stats.width").value(20))
                .andExpect(jsonPath("$.stats.robotSlots").value(6))
                .andExpect(jsonPath("$.floor.robots.length()").value(4));
        mvc.perform(post("/api/players/me/upgrades/robo-plus").header("X-Player-Token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stats.robots").value(5))
                .andExpect(jsonPath("$.floor.robots.length()").value(5));
    }

    @Test
    void filialNovaZeraOGalpaoEGuardaOPrestigio() throws Exception {
        Player player = players.findById(playerId).orElseThrow();
        for (String id : List.of("galpao-2", "galpao-3", "robo-2", "garra-2", "scanner", "gps")) {
            player.buy(id, 0);
        }
        player.earnShift(40_000);
        players.save(player);
        mvc.perform(post("/api/players/me/branches").header("X-Player-Token", token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"mutators\":[]}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("faltam $10000")));

        player = players.findById(playerId).orElseThrow();
        player.earnShift(10_000);
        players.save(player);
        mvc.perform(get("/api/players/me").header("X-Player-Token", token))
                .andExpect(jsonPath("$.branch.number").value(1))
                .andExpect(jsonPath("$.branch.canOpen").value(true))
                .andExpect(jsonPath("$.branch.multiplier").value(1.0));
        mvc.perform(post("/api/players/me/branches").header("X-Player-Token", token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"mutators\":[\"quebra\",\"ruido\"]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.money").value(0))
                .andExpect(jsonPath("$.branch.number").value(2))
                .andExpect(jsonPath("$.branch.earnings").value(0))
                .andExpect(jsonPath("$.branch.multiplier", greaterThan(1.2)))
                .andExpect(jsonPath("$.stats.sizeLevel").value(1))
                .andExpect(jsonPath("$.stats.robots").value(1))
                .andExpect(jsonPath("$.stats.mutatorBonusPercent").value(35))
                .andExpect(jsonPath("$.stats.modules", org.hamcrest.Matchers.hasItems("scanner", "gps", "manutencao")))
                // a caçamba volta a 1, mas cargo_count() e cia. continuam compilando
                .andExpect(jsonPath("$.stats.carry").value(1))
                .andExpect(jsonPath("$.stats.modules", org.hamcrest.Matchers.hasItem("garra-2")))
                .andExpect(jsonPath("$.branch.mutators[?(@.id == 'quebra')].active").value(true));
        mvc.perform(post("/api/players/me/branches").header("X-Player-Token", token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"mutators\":[]}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("pavilhão")));
    }

    /** Turno livre e desafio com GPS e mapa de estoque: busca o item mais perto e leva até a doca. */
    private static final String FLEET_ROBOT = """
            fn go(gx, gy)
              while not (x() == gx and y() == gy) do
                let d = path_dir(gx, gy)
                if d == nil then wait() else move(d) end
              end
            end
            while true do
              if order_count() == 0 then wait()
              else
                let item = order(0)
                go(nearest_x(item), nearest_y(item))
                pick()
                go(dock_x(), dock_y())
                drop()
              end
            end
            """;

    /** Todos os contratos concluídos, sem mexer no saldo: libera turno livre, desafio e todo o vocabulário. */
    Player graduate() {
        Player player = players.findById(playerId).orElseThrow();
        com.armazemautonomo.economy.Curriculum.all().forEach(c -> player.completeContract(c.id(), 0));
        return players.save(player);
    }

    @Test
    void turnosAutomaticosPagamMetadeComTetoDeOitoHoras() throws Exception {
        completeUpTo("c20");
        mvc.perform(put("/api/players/me/code").header("X-Player-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(Map.of("code", "", "robots", List.of(FREE_LOOP), "mode", "FREE"))))
                .andExpect(status().isNoContent());
        mvc.perform(post("/api/players/me/away").header("X-Player-Token", token))
                .andExpect(jsonPath("$.shifts").value(0));

        Player player = players.findById(playerId).orElseThrow();
        long before = player.getMoney();
        player.touch(clock.instant().minus(java.time.Duration.ofMinutes(185)));
        players.save(player);
        String body = mvc.perform(post("/api/players/me/away").header("X-Player-Token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shifts").value(18))
                .andExpect(jsonPath("$.perShift", greaterThan(0)))
                .andReturn().getResponse().getContentAsString();
        long earnings = ((Number) JsonPath.read(body, "$.earnings")).longValue();
        long perShift = ((Number) JsonPath.read(body, "$.perShift")).longValue();
        org.assertj.core.api.Assertions.assertThat(earnings).isEqualTo(18 * perShift);
        mvc.perform(get("/api/players/me").header("X-Player-Token", token))
                .andExpect(jsonPath("$.money").value(before + earnings))
                .andExpect(jsonPath("$.nextShift").value(1));
        // os 5 minutos que sobraram ficam para a próxima vez, mas não fecham um turno
        mvc.perform(post("/api/players/me/away").header("X-Player-Token", token))
                .andExpect(jsonPath("$.shifts").value(0));

        player = players.findById(playerId).orElseThrow();
        player.touch(clock.instant().minus(java.time.Duration.ofDays(3)));
        players.save(player);
        mvc.perform(post("/api/players/me/away").header("X-Player-Token", token))
                .andExpect(jsonPath("$.shifts").value(48))
                .andExpect(jsonPath("$.earnings").value(48 * perShift));
    }

    @Test
    void turnosAutomaticosComCodigoQueNaoCompilaNaoPagam() throws Exception {
        graduate();
        mvc.perform(put("/api/players/me/code").header("X-Player-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(Map.of("code", "", "robots", List.of("move("), "mode", "FREE"))))
                .andExpect(status().isNoContent());
        Player player = players.findById(playerId).orElseThrow();
        player.touch(clock.instant().minus(java.time.Duration.ofHours(1)));
        players.save(player);
        mvc.perform(post("/api/players/me/away").header("X-Player-Token", token))
                .andExpect(jsonPath("$.shifts").value(6))
                .andExpect(jsonPath("$.earnings").value(0))
                .andExpect(jsonPath("$.problem").isNotEmpty());
    }

    @Test
    void desafioDoDiaPagaSoAMelhoraEEntraNoRanking() throws Exception {
        play("", List.of(FLEET_ROBOT), "DAILY")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("desafio do dia")));
        graduate();
        mvc.perform(get("/api/players/me").header("X-Player-Token", token))
                .andExpect(jsonPath("$.daily.stats.robots").value(4))
                .andExpect(jsonPath("$.daily.floor.robots.length()").value(4))
                .andExpect(jsonPath("$.daily.best").doesNotExist());

        String body = play("", List.of(FLEET_ROBOT), "DAILY")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mode").value("DAILY"))
                .andExpect(jsonPath("$.result.delivered", greaterThan(0)))
                .andExpect(jsonPath("$.previousBest").value(0))
                .andExpect(jsonPath("$.rank", greaterThan(0)))
                .andExpect(jsonPath("$.medals[?(@.id == 'desafiante')]").isNotEmpty())
                .andReturn().getResponse().getContentAsString();
        long earned = ((Number) JsonPath.read(body, "$.result.earnings")).longValue();
        org.assertj.core.api.Assertions.assertThat(((Number) JsonPath.read(body, "$.earnings")).longValue())
                .isEqualTo(earned);

        // o mesmo código de novo não supera o recorde do dia: não paga nem muda o ranking
        play("", List.of(FLEET_ROBOT), "DAILY")
                .andExpect(jsonPath("$.earnings").value(0))
                .andExpect(jsonPath("$.previousBest").value(earned))
                .andExpect(jsonPath("$.medals.length()").value(0));
        mvc.perform(get("/api/players/me").header("X-Player-Token", token))
                .andExpect(jsonPath("$.daily.best").value(earned))
                .andExpect(jsonPath("$.daily.rank", greaterThan(0)))
                .andExpect(jsonPath("$.daily.top[?(@.you == true)].earnings").value(org.hamcrest.Matchers.hasItem((int) earned)))
                .andExpect(jsonPath("$.daily.top[0].name", containsString("Armazém ")))
                .andExpect(jsonPath("$.nextShift").value(1))
                .andExpect(jsonPath("$.medals[?(@.id == 'desafiante')].earned").value(org.hamcrest.Matchers.hasItem(true)));
    }

    @Test
    void medalhasDoTurnoLivreDaoExperiencia() throws Exception {
        graduate();
        String body = play("", List.of(FREE_LOOP), "FREE")
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        List<Object> medals = JsonPath.read(body, "$.medals");
        long xp = ((Number) JsonPath.read(body, "$.xp")).longValue();
        mvc.perform(get("/api/players/me").header("X-Player-Token", token))
                .andExpect(jsonPath("$.reputation.xp").value((int) (xp + medals.size() * com.armazemautonomo.economy.Medal.XP)))
                .andExpect(jsonPath("$.medals.length()").value(com.armazemautonomo.economy.Medal.values().length));
    }

    @Test
    void salvaCodigo() throws Exception {
        mvc.perform(put("/api/players/me/code").header("X-Player-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(Map.of("code", "", "robots", List.of("move(east)")))))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/players/me").header("X-Player-Token", token))
                .andExpect(jsonPath("$.robotScripts[0]").value("move(east)"));
    }

    @Test
    void contratoETurnoLivreGuardamCodigosSeparados() throws Exception {
        play("", List.of("move(east)\nmove(east)"), null).andExpect(status().isOk());
        mvc.perform(put("/api/players/me/code").header("X-Player-Token", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(JSON.writeValueAsString(Map.of("code", "", "robots", List.of("// livre"), "mode", "FREE"))))
                .andExpect(status().isNoContent());
        mvc.perform(get("/api/players/me").header("X-Player-Token", token))
                .andExpect(jsonPath("$.contractRobots[0]").value("move(east)\nmove(east)"))
                .andExpect(jsonPath("$.robotScripts[0]").value("// livre"));
    }

    @Test
    void tokenDesconhecidoOuAusente() throws Exception {
        mvc.perform(get("/api/players/me").header("X-Player-Token", "00000000-0000-0000-0000-000000000000"))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/players/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/players/me").header("X-Player-Token", "nao-e-um-token")).andExpect(status().isUnauthorized());
    }
}
