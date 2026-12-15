package com.armazemautonomo.auth;

import com.armazemautonomo.player.PlayerRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Faxina diária do banco: sessões vencidas e convidados de antes do login obrigatório que nunca entraram com o
 * Google (eles não jogam mais; o armazém só serviria para ser levado para uma conta).
 */
@Component
public class Housekeeping {

    private static final Logger log = LoggerFactory.getLogger(Housekeeping.class);

    private final PlayerSessionRepository sessions;
    private final PlayerRepository players;
    private final AuthService auth;
    private final Clock clock;
    private final Duration guestRetention;

    public Housekeeping(PlayerSessionRepository sessions, PlayerRepository players, AuthService auth, Clock clock,
                        @Value("${auth.guest-retention:180d}") Duration guestRetention) {
        this.sessions = sessions;
        this.players = players;
        this.auth = auth;
        this.clock = clock;
        this.guestRetention = guestRetention;
    }

    @Scheduled(cron = "${housekeeping.cron:0 30 4 * * *}")
    @Transactional
    public void run() {
        Instant now = Instant.now(clock);
        int expired = sessions.deleteUnusedSince(now.minus(auth.sessionTtl()));
        int guests = players.deleteGuestsIdleSince(now.minus(guestRetention));
        if (expired > 0 || guests > 0) {
            log.info("Faxina: {} sessões vencidas e {} convidados antigos apagados", expired, guests);
        }
    }
}
