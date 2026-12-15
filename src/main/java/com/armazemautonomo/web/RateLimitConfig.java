package com.armazemautonomo.web;

import com.armazemautonomo.auth.AuthWebConfig;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.MediaType;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;

/**
 * Freio contra abuso da API, por minuto: cada IP tem um teto geral, o login com Google tem um teto por IP e os
 * turnos (que rodam a simulação inteira no servidor) têm um teto por sessão. Passou do teto: 429.
 * <p>
 * O IP é o {@code remoteAddr}; atrás de um proxy, ligue {@code server.forward-headers-strategy=framework}
 * (variável {@code FORWARD_HEADERS}) para ele vir do {@code X-Forwarded-For}.
 */
@Configuration
public class RateLimitConfig implements WebMvcConfigurer {

    private static final Duration MINUTE = Duration.ofMinutes(1);

    private final RateLimiter api;
    private final RateLimiter logins;
    private final RateLimiter shifts;

    public RateLimitConfig(Clock clock,
                           @Value("${rate.api-per-minute:300}") int apiPerMinute,
                           @Value("${rate.logins-per-minute:10}") int loginsPerMinute,
                           @Value("${rate.shifts-per-minute:30}") int shiftsPerMinute) {
        this.api = new RateLimiter(apiPerMinute, MINUTE, clock);
        this.logins = new RateLimiter(loginsPerMinute, MINUTE, clock);
        this.shifts = new RateLimiter(shiftsPerMinute, MINUTE, clock);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
                    throws IOException {
                String ip = request.getRemoteAddr();
                if (!check(api, "ip:" + ip, response, "Muitas requisições deste endereço.")) return false;
                String path = request.getRequestURI();
                boolean post = "POST".equals(request.getMethod());
                if (post && path.equals("/api/auth/google")) {
                    return check(logins, "login:" + ip, response, "Muitas tentativas de login.");
                }
                if (post && path.equals("/api/players/me/shifts")) {
                    String token = request.getHeader(AuthWebConfig.TOKEN_HEADER);
                    return check(shifts, "shift:" + (token == null ? ip : token), response,
                            "Muitos turnos seguidos.");
                }
                return true;
            }
        }).addPathPatterns("/api/**");
    }

    private static boolean check(RateLimiter limiter, String key, HttpServletResponse response, String what)
            throws IOException {
        if (limiter.tryAcquire(key)) return true;
        long wait = limiter.secondsToReset(key);
        response.setStatus(429);
        response.setHeader("Retry-After", Long.toString(wait));
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write("""
                {"type":"about:blank","title":"Calma aí","status":429,"detail":"%s Espere %d s e tente de novo."}"""
                .formatted(what, wait));
        return false;
    }
}
