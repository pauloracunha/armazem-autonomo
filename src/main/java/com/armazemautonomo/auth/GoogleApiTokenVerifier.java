package com.armazemautonomo.auth;

import com.google.api.client.googleapis.auth.oauth2.GoogleIdToken;
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.gson.GsonFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.util.List;
import java.util.Optional;

/**
 * Verificação com a biblioteca oficial do Google: confere a assinatura com as chaves públicas do Google
 * (guardadas em cache), o emissor, o público ({@code aud} = nosso ID de cliente) e a validade.
 */
@Component
public class GoogleApiTokenVerifier implements GoogleTokenVerifier {

    private static final Logger log = LoggerFactory.getLogger(GoogleApiTokenVerifier.class);

    private final String clientId;
    private final GoogleIdTokenVerifier verifier;

    public GoogleApiTokenVerifier(@Value("${auth.google.client-id:}") String clientId) {
        this.clientId = clientId == null || clientId.isBlank() ? null : clientId.trim();
        this.verifier = this.clientId == null ? null
                : new GoogleIdTokenVerifier.Builder(new NetHttpTransport(), GsonFactory.getDefaultInstance())
                        .setAudience(List.of(this.clientId))
                        .build();
    }

    @Override
    public String clientId() {
        return clientId;
    }

    @Override
    public Optional<GoogleIdentity> verify(String idToken) {
        if (verifier == null || idToken == null || idToken.isBlank()) {
            return Optional.empty();
        }
        try {
            GoogleIdToken token = verifier.verify(idToken);
            if (token == null) {
                return Optional.empty();
            }
            GoogleIdToken.Payload payload = token.getPayload();
            return Optional.of(new GoogleIdentity(payload.getSubject(), payload.getEmail(), (String) payload.get("name")));
        } catch (IllegalArgumentException e) {
            return Optional.empty(); // não é um JWT
        } catch (GeneralSecurityException | IOException e) {
            log.warn("Falha ao validar o login do Google: {}", e.toString());
            return Optional.empty();
        }
    }
}
