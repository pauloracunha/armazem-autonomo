package com.armazemautonomo.web;

import com.armazemautonomo.auth.FakeGoogle;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {"rate.logins-per-minute=3", "rate.shifts-per-minute=2"})
@AutoConfigureMockMvc
@Import(FakeGoogle.class)
class WebProtectionTest {

    @Autowired
    MockMvc mvc;

    @Test
    void turnosELoginsDemaisRecebem429() throws Exception {
        String token = FakeGoogle.newPlayer(mvc);
        for (int i = 0; i < 2; i++) {
            mvc.perform(post("/api/players/me/shifts").header("X-Player-Token", token)
                            .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"\",\"robots\":[\"move(east)\"]}"))
                    .andExpect(status().isOk());
        }
        mvc.perform(post("/api/players/me/shifts").header("X-Player-Token", token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"code\":\"\",\"robots\":[\"move(east)\"]}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists("Retry-After"))
                .andExpect(jsonPath("$.detail", containsString("Muitos turnos seguidos")));
        // outra coisa da mesma sessão continua liberada
        mvc.perform(get("/api/players/me").header("X-Player-Token", token)).andExpect(status().isOk());

        FakeGoogle.newPlayer(mvc);
        FakeGoogle.newPlayer(mvc);
        mvc.perform(post("/api/auth/google").contentType(MediaType.APPLICATION_JSON).content("{\"credential\":\"ok:x\"}"))
                .andExpect(status().isTooManyRequests());
    }

    @Test
    void respostasLevamCabecalhosDeSeguranca() throws Exception {
        mvc.perform(get("/"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Security-Policy", containsString("https://accounts.google.com/gsi/client")))
                .andExpect(header().string("Content-Security-Policy", containsString("frame-ancestors 'none'")))
                .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                .andExpect(header().doesNotExist("Strict-Transport-Security"));
        mvc.perform(get("/api/auth/config").secure(true))
                .andExpect(header().string("Strict-Transport-Security", containsString("max-age=")));
    }

    @Test
    void paginasDePrivacidadeETermos() throws Exception {
        mvc.perform(get("/privacidade.html")).andExpect(status().isOk())
                .andExpect(org.springframework.test.web.servlet.result.MockMvcResultMatchers.content()
                        .string(containsString("LGPD")));
        mvc.perform(get("/termos.html")).andExpect(status().isOk());
        // sem LEGAL_OPERATOR/LEGAL_EMAIL as páginas se mostram como rascunho
        mvc.perform(get("/api/legal"))
                .andExpect(jsonPath("$.complete").value(false))
                .andExpect(jsonPath("$.operator").doesNotExist());
    }
}
