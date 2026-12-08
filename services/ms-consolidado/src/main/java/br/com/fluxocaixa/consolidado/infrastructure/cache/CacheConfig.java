package br.com.fluxocaixa.consolidado.infrastructure.cache;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cache.Cache;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import org.springframework.data.redis.serializer.StringRedisSerializer;

import java.time.Duration;

@Configuration
public class CacheConfig implements CachingConfigurer {

    private static final Logger log = LoggerFactory.getLogger(CacheConfig.class);

    @Bean
    RedisCacheConfiguration configuracaoDoCache(@Value("${app.cache.ttl-segundos:60}") long ttl) {
        return RedisCacheConfiguration.defaultCacheConfig()
                // TTL curto: o consolidado e eventualmente consistente por natureza, mas
                // um cache longo transformaria segundos de defasagem em minutos.
                .entryTtl(Duration.ofSeconds(ttl))
                .disableCachingNullValues()
                .prefixCacheNameWith("consolidado:")
                .serializeKeysWith(RedisSerializationContext.SerializationPair
                        .fromSerializer(new StringRedisSerializer()));
    }

    /**
     * Degradacao graciosa: Redis fora do ar NAO pode derrubar a leitura do consolidado.
     *
     * Sem este handler, qualquer falha do cache viraria 500 — e o requisito de no maximo
     * 5% de perda seria estourado por uma dependencia que e apenas uma otimizacao.
     */
    @Override
    @Bean
    public CacheErrorHandler errorHandler() {
        return new CacheErrorHandler() {
            @Override
            public void handleCacheGetError(RuntimeException e, Cache cache, Object key) {
                log.warn("falha ao ler o cache {} chave={}: {} — seguindo para o banco",
                        cache.getName(), key, e.toString());
            }

            @Override
            public void handleCachePutError(RuntimeException e, Cache cache, Object key, Object value) {
                log.warn("falha ao gravar no cache {} chave={}: {}", cache.getName(), key, e.toString());
            }

            @Override
            public void handleCacheEvictError(RuntimeException e, Cache cache, Object key) {
                log.warn("falha ao invalidar o cache {} chave={}: {}", cache.getName(), key, e.toString());
            }

            @Override
            public void handleCacheClearError(RuntimeException e, Cache cache) {
                log.warn("falha ao limpar o cache {}: {}", cache.getName(), e.toString());
            }
        };
    }
}
