package com.armazemautonomo.auth;

import com.armazemautonomo.player.Player;
import com.armazemautonomo.player.PlayerNotFoundException;
import com.armazemautonomo.player.PlayerRepository;
import com.armazemautonomo.player.PlayerService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Quem está jogando. Dois tipos de token chegam no cabeçalho {@code X-Player-Token}:
 * <ul>
 *   <li>convidado: o próprio id do jogador (UUID), como sempre foi; deixa de valer quando o jogador
 *   vincula uma conta Google, para que o id não funcione como senha de uma conta;</li>
 *   <li>sessão: um token aleatório entregue ao entrar com Google; o banco guarda só o hash.</li>
 * </ul>
 */
@Service
public class AuthService {

    private static final SecureRandom RANDOM = new SecureRandom();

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

    public AuthService(GoogleTokenVerifier google, PlayerRepository players, PlayerService playerService,
                       PlayerSessionRepository sessions, Clock clock) {
        this.google = google;
        this.players = players;
        this.playerService = playerService;
        this.sessions = sessions;
        this.clock = clock;
    }

    /** ID do cliente OAuth para o botão do navegador; nulo se o login com Google estiver desligado. */
    public String googleClientId() {
        return google.clientId();
    }

    /** O jogador do token, ou erro: 401 sem sessão válida, 404 se o convidado não existe mais. */
    @Transactional(readOnly = true)
    public UUID resolve(String token) {
        if (token == null || token.isBlank()) {
            throw new UnauthorizedException("Entre no jogo de novo.");
        }
        UUID guest = parseUuid(token);
        if (guest != null) {
            if (players.existsByIdAndGoogleSubIsNull(guest)) {
                return guest;
            }
            if (players.existsById(guest)) {
                throw new UnauthorizedException("Este armazém está vinculado a uma conta Google: entre com o Google.");
            }
            throw new PlayerNotFoundException();
        }
        return sessions.findById(hash(token)).map(PlayerSession::getPlayerId)
                .orElseThrow(() -> new UnauthorizedException("Sua sessão terminou: entre com o Google de novo."));
    }

    /**
     * Entra com Google. A conta que já tem armazém abre o dela; senão o convidado deste navegador (se houver)
     * passa a ser da conta, com todo o progresso; senão nasce um jogador novo.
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
