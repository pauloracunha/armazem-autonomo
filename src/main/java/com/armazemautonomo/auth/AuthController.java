package com.armazemautonomo.auth;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/** Login com Google. */
@RestController
@RequestMapping("/api/auth")
public class AuthController {

    public record AuthConfig(String googleClientId) { }

    /** @param credential o ID token que o Google Identity Services entrega ao navegador */
    public record GoogleLoginRequest(@NotBlank String credential) { }

    public record LoginResponse(String token, AuthService.Outcome outcome, boolean guestLeftBehind) { }

    private final AuthService auth;

    public AuthController(AuthService auth) {
        this.auth = auth;
    }

    /** O navegador só mostra o botão do Google se houver ID de cliente configurado. */
    @GetMapping("/config")
    public AuthConfig config() {
        return new AuthConfig(auth.googleClientId());
    }

    /** Entra com Google. Se o navegador mandar o token do convidado, o progresso dele vai para a conta. */
    @PostMapping("/google")
    public LoginResponse google(@Valid @RequestBody GoogleLoginRequest request,
                                @RequestHeader(value = AuthWebConfig.TOKEN_HEADER, required = false) String current) {
        AuthService.Login login = auth.loginWithGoogle(request.credential(), current);
        return new LoginResponse(login.token(), login.outcome(), login.guestLeftBehind());
    }

    @PostMapping("/logout")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void logout(@RequestHeader(value = AuthWebConfig.TOKEN_HEADER, required = false) String token) {
        auth.logout(token);
    }
}
