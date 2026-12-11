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
class GameControllerTest {

    private static final JsonMapper JSON = JsonMapper.builder().build();

    /** Turno livre com o que se sabe no contrato 6: buscar a caixa em loop, sem if. */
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

    String token;

    @BeforeEach
    void novoJogador() throws Exception {
        String body = mvc.perform(post("/api/players"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.money").value(0))
                .andExpect(jsonPath("$.contract.id").value("c01"))
                .andExpect(jsonPath("$.contract.unlocks[0]").value("move"))
                .andExpect(jsonPath("$.freeShifts").value(false))
                .andExpect(jsonPath("$.commonTab").value(false))
                .andExpect(jsonPath("$.contractRobots.length()").value(1))
                .andExpect(jsonPath("$.robotScripts.length()").value(0))
                .andExpect(jsonPath("$.starterRobot", containsString("while true do")))
                .andExpect(jsonPath("$.starterRobot", org.hamcrest.Matchers.not(containsString("let "))))
                .andReturn().getResponse().getContentAsString();
        token = JsonPath.read(body, "$.token");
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
        for (int i = 1; i <= Integer.parseInt(lastId.substring(1)); i++) {
            String id = "c%02d".formatted(i);
            List<String> sol = CurriculumTest.solution(id);
            play(sol.getFirst(), sol.subList(1, sol.size()), null)
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.contract").value(id))
                    .andExpect(jsonPath("$.completed").value(true));
        }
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
                .andExpect(jsonPath("$.detail", containsString("Repetição")));
    }

    @Test
    void depoisDaRepeticaoTurnoLivrePagaEArvoreLibera() throws Exception {
        completeUpTo("c06");
        mvc.perform(get("/api/players/me").header("X-Player-Token", token))
                .andExpect(jsonPath("$.freeShifts").value(true))
                .andExpect(jsonPath("$.money").value(50))
                .andExpect(jsonPath("$.contract.id").value("c07"));

        for (int i = 1; i <= 2; i++) {
            play("", List.of(FREE_LOOP), "FREE")
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.mode").value("FREE"))
                    .andExpect(jsonPath("$.number").value(i))
                    .andExpect(jsonPath("$.earnings", greaterThan(0)))
                    .andExpect(jsonPath("$.goal.text").isString())
                    .andExpect(jsonPath("$.goal.reward", greaterThan(0)))
                    .andExpect(jsonPath("$.xp", greaterThan(0)))
                    .andExpect(jsonPath("$.bonus").value(0))
                    .andExpect(jsonPath("$.level").value(1))
                    .andExpect(jsonPath("$.grade").isString())
                    .andExpect(jsonPath("$.orders[0].golden").isBoolean());
        }
        mvc.perform(get("/api/players/me").header("X-Player-Token", token))
                .andExpect(jsonPath("$.reputation.level").value(1))
                .andExpect(jsonPath("$.reputation.xp", greaterThan(0)))
                .andExpect(jsonPath("$.reputation.nextLevel").value(100))
                .andExpect(jsonPath("$.history[0].grade").isString());

        mvc.perform(post("/api/players/me/upgrades/robo-2").header("X-Player-Token", token))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("Contrato 13")));
        mvc.perform(post("/api/players/me/upgrades/turno-longo").header("X-Player-Token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stats.maxTicks").value(200))
                .andExpect(jsonPath("$.history.length()").value(2));
    }

    @Test
    void melhoriaContinuaSobeDeNivelEFicaMaisCara() throws Exception {
        UUID id = UUID.fromString(token);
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
        Player player = players.findById(UUID.fromString(token)).orElseThrow();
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
        Player player = players.findById(UUID.fromString(token)).orElseThrow();
        for (String id : List.of("galpao-2", "galpao-3", "robo-2", "scanner", "gps")) {
            player.buy(id, 0);
        }
        player.earnShift(40_000);
        players.save(player);
        mvc.perform(post("/api/players/me/branches").header("X-Player-Token", token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"mutators\":[]}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("faltam $10000")));

        player = players.findById(UUID.fromString(token)).orElseThrow();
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
                .andExpect(jsonPath("$.branch.mutators[?(@.id == 'quebra')].active").value(true));
        mvc.perform(post("/api/players/me/branches").header("X-Player-Token", token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"mutators\":[]}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail", containsString("pavilhão")));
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
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/players/me")).andExpect(status().isBadRequest());
    }
}
