package com.matchmaker.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.ConsumerFactory;
import org.springframework.kafka.core.DefaultKafkaConsumerFactory;
import org.springframework.kafka.listener.ContainerProperties;

import java.util.HashMap;
import java.util.Map;

/**
 * Kafka configuration.
 *
 * Spring Kafka picks up producer/consumer settings from application.yml automatically.
 * This class only defines the application-managed Kafka topic so that it is created
 * on startup if it does not already exist (requires broker auto-create topics or
 * the AdminClient permission).
 *
 * Topic design:
 *  - "player-matchmaking-queue" – each message is a JSON-serialised {@link com.matchmaker.player.Player}.
 *    The Player Service publishes here; the MatchmakingKafkaConsumer reads from here.
 *  - 3 partitions allow parallel consumption if we scale to multiple Matchmaking
 *    Consumer instances (one per region, for example).
 *  - Replication factor of 1 is fine for local/single-broker setups; raise to 3 in prod.
 */
@Configuration
public class KafkaConfig {

    @Value("${matchmaking.kafka.topic:player-matchmaking-queue}")
    private String topic;

    @Value("${spring.kafka.bootstrap-servers:localhost:9092}")
    private String bootstrapServers;

    @Value("${spring.kafka.consumer.group-id:matchmaking-service}")
    private String groupId;

    /**
     * Explicit ConsumerFactory — ensures StringDeserializer is used and
     * auto-commit is disabled regardless of Spring Boot auto-config order.
     */
    @Bean
    public ConsumerFactory<String, String> consumerFactory() {
        Map<String, Object> props = new HashMap<>();
        props.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,   bootstrapServers);
        props.put(ConsumerConfig.GROUP_ID_CONFIG,            groupId);
        props.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG,   "earliest");
        props.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG,  false);
        props.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG,   StringDeserializer.class);
        props.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, StringDeserializer.class);
        // Needed when single-node Kafka is used (default replication factor = 1)
        props.put("offsets.topic.replication.factor", "1");
        return new DefaultKafkaConsumerFactory<>(props);
    }

    /**
     * Explicit listener container factory with MANUAL_IMMEDIATE ack mode.
     *
     * Spring Boot 3 auto-configuration does NOT reliably apply ack-mode from
     * application.yml when the @KafkaListener method declares an Acknowledgment
     * parameter — the listener container quietly fails to start without this bean.
     */
    @Bean
    public ConcurrentKafkaListenerContainerFactory<String, String> kafkaListenerContainerFactory(
            ConsumerFactory<String, String> consumerFactory) {
        ConcurrentKafkaListenerContainerFactory<String, String> factory =
                new ConcurrentKafkaListenerContainerFactory<>();
        factory.setConsumerFactory(consumerFactory);
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.MANUAL_IMMEDIATE);
        return factory;
    }

    /**
     * Declares the Kafka topic on startup if it does not already exist.
     */
    @Bean
    public NewTopic playerMatchmakingTopic() {
        return TopicBuilder
                .name(topic)
                .partitions(3)
                .replicas(1)
                .build();
    }
}
