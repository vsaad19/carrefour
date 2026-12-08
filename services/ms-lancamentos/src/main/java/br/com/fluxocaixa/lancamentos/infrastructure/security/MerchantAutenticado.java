package br.com.fluxocaixa.lancamentos.infrastructure.security;

import org.springframework.security.oauth2.jwt.Jwt;

import java.util.UUID;

/**
 * Isolamento multi-tenant.
 *
 * O merchantId vem SEMPRE do token, nunca do path ou do corpo da requisicao.
 * Aceitar o identificador do cliente abriria IDOR: bastaria trocar o id na URL
 * para ler o caixa de outro comerciante.
 */
public final class MerchantAutenticado {

    public static final String CLAIM = "merchant_id";

    private MerchantAutenticado() {
    }

    public static UUID id(Jwt jwt) {
        var valor = jwt.getClaimAsString(CLAIM);
        if (valor == null || valor.isBlank()) {
            throw new TokenSemMerchantException();
        }
        try {
            return UUID.fromString(valor);
        } catch (IllegalArgumentException e) {
            throw new TokenSemMerchantException();
        }
    }

    public static String solicitante(Jwt jwt) {
        var sub = jwt.getClaimAsString("preferred_username");
        return sub != null ? sub : jwt.getSubject();
    }

    public static class TokenSemMerchantException extends RuntimeException {
        public TokenSemMerchantException() {
            super("Token nao contem a claim obrigatoria '" + CLAIM + "'");
        }
    }
}
