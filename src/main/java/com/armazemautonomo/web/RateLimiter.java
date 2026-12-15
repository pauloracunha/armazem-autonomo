package com.armazemautonomo.web;

import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Limite simples por chave em janela fixa, em memória (uma instância do app). Ao passar de
 * {@value #MAX_KEYS} chaves, as janelas vencidas são descartadas.
 */
public final class RateLimiter {

    static final int MAX_KEYS = 50_000;

    private record Window(long start, int count) { }

    private final int limit;
    private final long windowMillis;
    private final Clock clock;
    private final ConcurrentHashMap<String, Window> windows = new ConcurrentHashMap<>();

    public RateLimiter(int limit, Duration window, Clock clock) {
        this.limit = limit;
        this.windowMillis = window.toMillis();
        this.clock = clock;
    }

    /** Conta uma requisição da chave; falso se ela já passou do limite nesta janela. */
    public boolean tryAcquire(String key) {
        long now = clock.millis();
        if (windows.size() > MAX_KEYS) {
            windows.values().removeIf(w -> now - w.start() >= windowMillis);
        }
        Window w = windows.compute(key, (k, old) -> old == null || now - old.start() >= windowMillis
                ? new Window(now, 1)
                : new Window(old.start(), old.count() + 1));
        return w.count() <= limit;
    }

    /** Segundos até a janela da chave virar (para o cabeçalho Retry-After). */
    public long secondsToReset(String key) {
        Window w = windows.get(key);
        if (w == null) return 0;
        return Math.max(1, (w.start() + windowMillis - clock.millis() + 999) / 1000);
    }
}
