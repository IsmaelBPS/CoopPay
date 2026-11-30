package com.ismael.CoopPay.shared.exception;

/** Mensagem genérica de propósito: não diferencia e-mail inexistente de senha errada. */
public class InvalidCredentialsException extends RuntimeException {

    public InvalidCredentialsException() {
        super("Credenciais inválidas");
    }
}
