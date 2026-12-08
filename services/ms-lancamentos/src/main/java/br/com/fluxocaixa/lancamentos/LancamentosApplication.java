package br.com.fluxocaixa.lancamentos;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.resilience.annotation.EnableResilientMethods;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@EnableResilientMethods
public class LancamentosApplication {
    public static void main(String[] args) {
        SpringApplication.run(LancamentosApplication.class, args);
    }
}
