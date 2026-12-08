package br.com.fluxocaixa.consolidado.api;

import br.com.fluxocaixa.consolidado.infrastructure.security.MerchantAutenticado;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.resilience.InvocationRejectedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.client.RestClientException;

import java.util.stream.Collectors;

@RestControllerAdvice
public class TratadorDeErros {

    private static final Logger log = LoggerFactory.getLogger(TratadorDeErros.class);

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail validacao(MethodArgumentNotValidException e) {
        var detalhe = e.getBindingResult().getFieldErrors().stream()
                .map(f -> f.getField() + ": " + f.getDefaultMessage())
                .collect(Collectors.joining("; "));
        var problema = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, detalhe);
        problema.setTitle("Requisicao invalida");
        return problema;
    }

    @ExceptionHandler(MerchantAutenticado.TokenSemMerchantException.class)
    ProblemDetail tokenInvalido(MerchantAutenticado.TokenSemMerchantException e) {
        var problema = ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, e.getMessage());
        problema.setTitle("Token sem contexto de comerciante");
        return problema;
    }

    /**
     * Bulkhead atingido: devolve 429 com Retry-After em vez de enfileirar e estourar
     * o timeout do cliente. Rejeitar rapido preserva a latencia de quem ja esta sendo atendido.
     */
    @ExceptionHandler(InvocationRejectedException.class)
    ProblemDetail excessoDeConcorrencia(InvocationRejectedException e) {
        log.warn("requisicao rejeitada pelo limite de concorrencia: {}", e.getMessage());
        var problema = ProblemDetail.forStatusAndDetail(HttpStatus.TOO_MANY_REQUESTS,
                "Servico no limite de concorrencia. Tente novamente em instantes.");
        problema.setTitle("Limite de concorrencia atingido");
        return problema;
    }

    /**
     * Falha ao falar com o ms-lancamentos durante um rebuild. Nao afeta a leitura
     * do consolidado, que continua sendo servida pelo read model.
     */
    @ExceptionHandler(RestClientException.class)
    ProblemDetail dependenciaIndisponivel(RestClientException e) {
        log.error("ms-lancamentos indisponivel durante reprocessamento: {}", e.toString());
        var problema = ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "Nao foi possivel ler o livro de lancamentos. O consolidado atual permanece disponivel.");
        problema.setTitle("Dependencia indisponivel");
        return problema;
    }
}
