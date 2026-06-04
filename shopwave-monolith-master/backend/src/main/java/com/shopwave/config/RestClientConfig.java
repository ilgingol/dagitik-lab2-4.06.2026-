package com.shopwave.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestClientCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * LAB-6: RestClient timeout konfigürasyonu.
 *
 * Connect timeout: inventory-service'e bağlanma süresi
 * Read timeout:    inventory-service'in yanıt verme süresi
 *
 * Timeout aşılırsa InventoryClient → InventoryTimeoutException fırlatır.
 */
@Configuration
public class RestClientConfig {

    @Value("${inventory.service.timeout.connect-ms:2000}")
    private int connectTimeoutMs;

    @Value("${inventory.service.timeout.read-ms:5000}")
    private int readTimeoutMs;

    @Bean
    public RestClientCustomizer restClientCustomizer() {
        return builder -> {
            SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
            factory.setConnectTimeout(connectTimeoutMs);
            factory.setReadTimeout(readTimeoutMs);
            builder.requestFactory(factory);
        };
    }
}
