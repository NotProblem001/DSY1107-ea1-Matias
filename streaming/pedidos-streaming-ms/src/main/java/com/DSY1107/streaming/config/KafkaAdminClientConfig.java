package com.DSY1107.streaming.config;

import org.apache.kafka.clients.admin.AdminClient;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.core.KafkaAdmin;

/** AdminClient para la API de administracion; reutiliza el bootstrap que ya configura Spring Boot en KafkaAdmin. */
@Configuration
public class KafkaAdminClientConfig {

	@Bean(destroyMethod = "close")
	public AdminClient adminClient(KafkaAdmin kafkaAdmin) {
		return AdminClient.create(kafkaAdmin.getConfigurationProperties());
	}
}
