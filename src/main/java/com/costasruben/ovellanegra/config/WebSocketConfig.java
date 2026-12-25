package com.costasruben.ovellanegra.config;

import com.costasruben.ovellanegra.tenant.StompTenantInterceptor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.messaging.simp.config.ChannelRegistration;
import org.springframework.messaging.simp.config.MessageBrokerRegistry;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.web.socket.config.annotation.EnableWebSocketMessageBroker;
import org.springframework.web.socket.config.annotation.StompEndpointRegistry;
import org.springframework.web.socket.config.annotation.WebSocketMessageBrokerConfigurer;

@Configuration
@EnableWebSocketMessageBroker
public class WebSocketConfig implements WebSocketMessageBrokerConfigurer {

    private final StompTenantInterceptor stompTenantInterceptor;
    private final String[] allowedOrigins;

    public WebSocketConfig(StompTenantInterceptor stompTenantInterceptor,
                           @Value("${cors.allowed-origins}") String[] allowedOrigins) {
        this.stompTenantInterceptor = stompTenantInterceptor;
        this.allowedOrigins = allowedOrigins;
    }

    @Override
    public void configureMessageBroker(MessageBrokerRegistry registry) {
        // Tópicos por restaurante: /topic/{rid}/cocina, /topic/{rid}/mesa/{id}, /topic/{rid}/carta, /topic/{rid}/sala
        // Con latidos en los dos sentidos: un wifi que se cae no cierra nada, y sin ellos ni el servidor ni el TPV se enteran.
        ThreadPoolTaskScheduler latidos = new ThreadPoolTaskScheduler();
        latidos.setPoolSize(1);
        latidos.setDaemon(true);
        latidos.setThreadNamePrefix("latidos-");
        latidos.initialize();
        registry.enableSimpleBroker("/topic").setHeartbeatValue(new long[]{10_000, 10_000}).setTaskScheduler(latidos);
        registry.setApplicationDestinationPrefixes("/app");
    }

    @Override
    public void configureClientInboundChannel(ChannelRegistration registration) {
        registration.interceptors(stompTenantInterceptor);
    }

    @Override
    public void registerStompEndpoints(StompEndpointRegistry registry) {
        registry.addEndpoint("/ws")
                .setAllowedOrigins(allowedOrigins)
                .withSockJS();
    }
}
