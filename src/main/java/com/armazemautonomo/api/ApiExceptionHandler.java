package com.armazemautonomo.api;

import com.armazemautonomo.auth.UnauthorizedException;
import com.armazemautonomo.lang.CompileException;
import com.armazemautonomo.sim.FleetProgram;
import com.armazemautonomo.player.GameRuleException;
import com.armazemautonomo.player.PlayerNotFoundException;
import com.armazemautonomo.player.PurchaseException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.net.URI;

@RestControllerAdvice
public class ApiExceptionHandler {

    /** Código que não compila: 422 com linha e coluna para o editor destacar. */
    @ExceptionHandler(CompileException.class)
    public ProblemDetail compileError(CompileException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_CONTENT, e.getMessage());
        problem.setTitle("Erro de compilação");
        problem.setType(URI.create("urn:armazem:compile-error"));
        problem.setProperty("line", e.line());
        problem.setProperty("column", e.column());
        if (e instanceof FleetProgram.ScriptCompileException scoped) {
            problem.setProperty("scope", scoped.scope());
            problem.setProperty("robot", scoped.robot());
        }
        return problem;
    }

    /** Sem sessão válida: o navegador mostra o login de novo. */
    @ExceptionHandler(UnauthorizedException.class)
    public ProblemDetail unauthorized(UnauthorizedException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, e.getMessage());
        problem.setTitle("Entre de novo");
        return problem;
    }

    @ExceptionHandler(PlayerNotFoundException.class)
    public ProblemDetail playerNotFound(PlayerNotFoundException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
        problem.setTitle("Jogador não encontrado");
        return problem;
    }

    @ExceptionHandler(PurchaseException.class)
    public ProblemDetail purchaseRefused(PurchaseException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        problem.setTitle("Compra recusada");
        return problem;
    }

    @ExceptionHandler(GameRuleException.class)
    public ProblemDetail gameRule(GameRuleException e) {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
        problem.setTitle("Ainda não");
        return problem;
    }

    /** Duas requisições alteraram o mesmo jogador ao mesmo tempo (bloqueio otimista). */
    @ExceptionHandler(OptimisticLockingFailureException.class)
    public ProblemDetail concurrentUpdate() {
        ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "Outra ação mudou seu armazém ao mesmo tempo. Tente de novo.");
        problem.setTitle("Conflito");
        return problem;
    }
}
