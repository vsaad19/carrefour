package br.com.fluxocaixa.lancamentos.api;

import br.com.fluxocaixa.lancamentos.domain.LancamentoNaoEncontradoException;
import br.com.fluxocaixa.lancamentos.domain.RegraDeNegocioException;
import br.com.fluxocaixa.lancamentos.infrastructure.security.MerchantAutenticado;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.stream.Collectors;

/**
 * Respostas de erro no formato RFC 7807. Mensagens nunca carregam dado de cliente
 * nem detalhe interno de infraestrutura.
 */
@RestControllerAdvice
public class TratadorDeErros {

    private static final Logger log = LoggerFactory.getLogger(TratadorDeErros.class);

    @ExceptionHandler(RegraDeNegocioException.class)
    ProblemDetail regraDeNegocio(RegraDeNegocioException e) {
        var problema = ProblemDetail.forStatusAndDetail(HttpStatus.UNPROCESSABLE_ENTITY, e.getMessage());
        problema.setTitle("Regra de negocio violada");
        return problema;
    }

    @ExceptionHandler(LancamentoNaoEncontradoException.class)
    ProblemDetail naoEncontrado(LancamentoNaoEncontradoException e) {
        var problema = ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
        problema.setTitle("Lancamento nao encontrado");
        return problema;
    }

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

    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail conflito(DataIntegrityViolationException e) {
        log.warn("violacao de integridade: {}", e.getMostSpecificCause().getMessage());
        var problema = ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT,
                "Conflito ao gravar o lancamento. Repita a requisicao com a mesma Idempotency-Key.");
        problema.setTitle("Conflito");
        return problema;
    }
}
