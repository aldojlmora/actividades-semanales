package mx.edu.backendacademico.config;

import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.cache.transaction.TransactionAwareCacheManagerProxy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableCaching
public class CacheConfig {
    @Bean
    CacheManager cacheManager() {
        // DECISIÓN U12 (ver README, sección "Decisión sobre la caché"):
        //  - Se conserva únicamente "alumnos" (lectura por id): objetos pequeños, acotados por
        //    los ids que se consultan y que se invalidan completos en cada escritura.
        //  - Se retira "alumnosLista": una lista sin límite que crece con la tabla y se vacía
        //    en cada escritura, por lo que casi nunca produce aciertos útiles.
        //  - La autorización por propietario se evalúa en el controlador DESPUÉS de la caché,
        //    de modo que la caché compartida nunca decide quién puede ver un registro.
        // Límites conocidos: sin TTL y sin coordinación entre réplicas (ver README).
        return new TransactionAwareCacheManagerProxy(new ConcurrentMapCacheManager("alumnos"));
    }
}
