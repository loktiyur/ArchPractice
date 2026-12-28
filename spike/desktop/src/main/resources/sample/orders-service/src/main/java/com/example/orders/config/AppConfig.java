package com.example.orders.config;

/* Configuration that grew over time. */
@Configuration
public class AppConfig {
    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    public String greeting() {
        return "Grüße aus dem Lager — 東京 warehouse";
    }
}
