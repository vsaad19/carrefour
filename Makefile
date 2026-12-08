.DEFAULT_GOAL := help
COMPOSE := docker compose -f deploy/docker-compose.yml

help: ## Lista os alvos disponiveis
	@grep -E '^[a-zA-Z_-]+:.*?## .*$$' $(MAKEFILE_LIST) | awk 'BEGIN {FS = ":.*?## "}; {printf "  \033[36m%-18s\033[0m %s\n", $$1, $$2}'

build: ## Compila os dois servicos
	./mvnw -B package -DskipTests

test: ## Testes unitarios
	./mvnw -B test

verify: ## Testes unitarios + integracao (sobe containers via Testcontainers; exige Docker)
	./mvnw -B verify

up: ## Sobe o ambiente local completo
	$(COMPOSE) up --build -d
	@echo "ms-lancamentos  http://localhost:8081/swagger-ui.html"
	@echo "ms-consolidado  http://localhost:8082/swagger-ui.html"
	@echo "Grafana         http://localhost:3000"
	@echo "Prometheus      http://localhost:9090"

down: ## Derruba o ambiente local
	$(COMPOSE) down

logs: ## Acompanha os logs dos dois servicos
	$(COMPOSE) logs -f ms-lancamentos ms-consolidado

token: ## Emite um token de desenvolvimento
	@curl -s -X POST "http://localhost:8081/dev/token" | sed -E 's/.*"access_token":"([^"]+)".*/\1/'

smoke: ## Fluxo ponta a ponta: lanca, espera o evento e le o consolidado
	@bash scripts/smoke.sh

carga: ## Teste de carga do consolidado (exige k6)
	@TOKEN=$$(curl -s -X POST "http://localhost:8082/dev/token" | sed -E 's/.*"access_token":"([^"]+)".*/\1/'); \
	k6 run -e TOKEN=$$TOKEN -e BASE_URL=http://localhost:8082 load-test/k6/consolidado-pico.js

.PHONY: help build test verify up down logs token smoke carga
