package br.com.fluxocaixa.lancamentos.infrastructure.security;

import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.MACSigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Emissor de token APENAS para o ambiente local (profile "dev").
 * Em qualquer outro ambiente o emissor e o Keycloak; este bean nem existe.
 */
@RestController
@RequestMapping("/dev")
@Profile("dev")
@Tag(name = "Dev", description = "Emissao de token para uso local — nao existe fora do profile dev")
public class DevTokenController {

    private final String segredo;

    public DevTokenController(@Value("${app.security.jwt.segredo}") String segredo) {
        this.segredo = segredo;
    }

    @PostMapping("/token")
    @Operation(summary = "Emite um JWT HS256 de desenvolvimento")
    public Map<String, Object> token(
            @RequestParam(defaultValue = "11111111-1111-1111-1111-111111111111") UUID merchantId,
            @RequestParam(defaultValue = "LANCAMENTO_ESCRITA,LANCAMENTO_LEITURA,LANCAMENTO_FECHAMENTO,CONSOLIDADO_LEITURA,SERVICO_INTERNO") String roles,
            @RequestParam(defaultValue = "3600") long expiraEmSegundos) throws Exception {

        var agora = Instant.now();
        var claims = new JWTClaimsSet.Builder()
                .subject("dev-user")
                .claim("preferred_username", "dev-user")
                .claim(MerchantAutenticado.CLAIM, merchantId.toString())
                .claim("roles", List.of(roles.split(",")))
                .issuer("http://localhost/dev")
                .issueTime(Date.from(agora))
                .expirationTime(Date.from(agora.plusSeconds(expiraEmSegundos)))
                .build();

        var jwt = new SignedJWT(new JWSHeader(JWSAlgorithm.HS256), claims);
        jwt.sign(new MACSigner(segredo.getBytes(StandardCharsets.UTF_8)));

        return Map.of(
                "access_token", jwt.serialize(),
                "token_type", "Bearer",
                "expires_in", expiraEmSegundos,
                "merchant_id", merchantId.toString());
    }
}
