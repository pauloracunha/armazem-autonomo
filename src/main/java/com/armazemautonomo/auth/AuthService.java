package com.armazemautonomo.auth;

import com.armazemautonomo.player.Player;
import com.armazemautonomo.player.PlayerRepository;
import com.armazemautonomo.player.PlayerService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Quem está jogando. Só joga quem entrou com o Google: o cabeçalho {@code X-Player-Token} leva um token
 * aleatório entregue no login, e o banco guarda só o hash dele.
 * <p>
 * Antes do login obrigatório havia convidados, identificados pelo próprio id (UUID). Esse id não abre mais
 * o jogo; serve só para, no login com Google, levar o armazém do convidado para a conta.
 */
@Service
public class AuthService {

    private static final SecureRandom RANDOM = new SecureRandom();

    /** Folga para renovar o último uso da sessão: evita uma escrita no banco a cada requisição. */
    private static final Duration TOUCH_EVERY = Duration.ofHours(1);

    /** Como terminou o login: conta que já existia, convidado vinculado agora ou jogador novo. */
    public enum Outcome { RETURNING, LINKED, CREATED }

    /**
     * @param token         token de sessão para o navegador guardar
     * @param guestLeftBehind o navegador tinha um convidado que não foi juntado (a conta Google já tinha armazém)
     */
    public record Login(String token, UUID playerId, Outcome outcome, boolean guestLeftBehind) { }

    private final GoogleTokenVerifier google;
    private final PlayerRepository players;
    private final PlayerService playerService;
    private final PlayerSessionRepository sessions;
    private final Clock clock;
    private final Duration sessionTtl;

    public AuthService(GoogleTokenVerifier google, PlayerRepository players, PlayerService playerService,
                       PlayerSessionRepository sessions, Clock clock,
                       @Value("${auth.session-ttl:60d}") Duration sessionTtl) {
        this.google = google;
        this.players = players;
        this.playerService = playerService;
        this.sessions = sessions;
        this.clock = clock;
        this.sessionTtl = sessionTtl;
    }

    /** Quanto tempo uma sessão vale sem uso. */
    public Duration sessionTtl() {
        return sessionTtl;
    }

    /** ID do cliente OAuth para o botão do navegador; nulo se o login com Google estiver desligado. */
    public String googleClientId() {
        return google.clientId();
    }

    /**
     * O jogador do token de sessão, ou 401 para quem não entrou com o Google. A sessão parada há mais de
     * {@code auth.session-ttl} expira (e é apagada); o uso renova o prazo.
     */
    @Transactional(noRollbackFor = UnauthorizedException.class)
    public UUID resolve(String token) {
        if (token == null || token.isBlank()) {
            throw new UnauthorizedException("Entre com o Google para jogar.");
        }
        if (parseUuid(token) != null) {
            // id de convidado da época antes do login obrigatório: não joga, mas o login leva o armazém junto
            throw new UnauthorizedException("Entre com o Google para jogar: o armazém deste navegador vai junto para a sua conta.");
        }
        PlayerSession session = sessions.findById(hash(token))
                .orElseThrow(() -> new UnauthorizedException("Sua sessão terminou: entre com o Google de novo."));
        Instant now = Instant.now(clock);
        if (session.getLastUsedAt().plus(sessionTtl).isBefore(now)) {
            sessions.delete(session);
            throw new UnauthorizedException("Sua sessão expirou: entre com o Google de novo.");
        }
        if (session.getLastUsedAt().plus(TOUCH_EVERY).isBefore(now)) {
            session.touch(now);
        }
        return session.getPlayerId();
    }

    /**
     * Entra com Google. A conta que já tem armazém abre o dela; senão o convidado antigo deste navegador
     * (se houver) passa a ser da conta, com todo o progresso; senão nasce um jogador novo.
     */
    @Transactional
    public Login loginWithGoogle(String credential, String currentToken) {
        if (google.clientId() == null) {
            throw new UnauthorizedException("O login com Google não está configurado neste servidor.");
        }
        GoogleIdentity identity = google.verify(credential)
                .orElseThrow(() -> new UnauthorizedException("Não foi possível confirmar o login do Google. Tente de novo."));
        Player guest = currentGuest(currentToken);
        Player player = players.findByGoogleSub(identity.sub()).orElse(null);
        Outcome outcome;
        if (player != null) {
            outcome = Outcome.RETURNING;
        } else if (guest != null) {
            player = guest;
            outcome = Outcome.LINKED;
        } else {
            player = playerService.create();
            outcome = Outcome.CREATED;
        }
        player.linkGoogle(identity.sub(), identity.email(), identity.name());
        players.save(player);
        String token = newToken();
        sessions.save(new PlayerSession(hash(token), player.getId(), Instant.now(clock)));
        boolean leftBehind = guest != null && !guest.getId().equals(player.getId());
        return new Login(token, player.getId(), outcome, leftBehind);
    }

    /** Sai: apaga a sessão deste navegador (as de outros aparelhos continuam). */
    @Transactional
    public void logout(String token) {
        if (token != null && !token.isBlank() && parseUuid(token) == null) {
            sessions.deleteById(hash(token));
        }
    }

    private Player currentGuest(String token) {
        UUID id = token == null ? null : parseUuid(token);
        return id == null ? null : players.findById(id).filter(Player::isGuest).orElse(null);
    }

    private static UUID parseUuid(String token) {
        try {
            return token.length() == 36 ? UUID.fromString(token) : null;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static String newToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
