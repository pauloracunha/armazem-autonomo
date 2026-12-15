package com.armazemautonomo.auth;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Parâmetro {@code UUID} de um controller: o id do jogador do cabeçalho {@code X-Player-Token}, já validado. */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
public @interface CurrentPlayer { }
