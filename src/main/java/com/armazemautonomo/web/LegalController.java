package com.armazemautonomo.web;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Quem responde pelo jogo, para as páginas de privacidade e termos. Vem do ambiente
 * ({@code LEGAL_OPERATOR}, {@code LEGAL_EMAIL}); vazio, as páginas avisam que são rascunho.
 */
@RestController
public class LegalController {

    public record LegalInfo(String operator, String contactEmail, boolean complete) { }

    private final LegalInfo info;

    public LegalController(@Value("${legal.operator:}") String operator,
                           @Value("${legal.contact-email:}") String contactEmail) {
        String op = operator.isBlank() ? null : operator.strip();
        String email = contactEmail.isBlank() ? null : contactEmail.strip();
        this.info = new LegalInfo(op, email, op != null && email != null);
    }

    @GetMapping("/api/legal")
    public LegalInfo legal() {
        return info;
    }
}
