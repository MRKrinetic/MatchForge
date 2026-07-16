package com.matchmaker.config;

import com.matchmaker.notification.MatchEventListener;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.listener.PatternTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.data.redis.listener.adapter.MessageListenerAdapter;
import org.springframework.data.redis.serializer.StringRedisSerializer;

/**
 * Redis configuration.
 *
 * Responsibilities:
 *  - Provides a {@link RedisTemplate} wired with String serializers so that
 *    all keys and values stored in Redis are plain UTF-8 strings (matching the
 *    JSON payloads used throughout the engine).
 *  - Wires up the Redis Pub/Sub listener container so that {@link MatchEventListener}
 *    automatically receives messages published to the "matchmaking:events" channel.
 */
@Configuration
public class RedisConfig {

    /**
     * RedisTemplate with String key/value serializers.
     * Used for: player KV store, match KV store, ZSet operations, SAdd/SMembers.
     */
    @Primary
    @Bean
    public RedisTemplate<String, String> redisTemplate(RedisConnectionFactory factory) {
        RedisTemplate<String, String> template = new RedisTemplate<>();
        template.setConnectionFactory(factory);

        StringRedisSerializer serializer = new StringRedisSerializer();
        template.setKeySerializer(serializer);
        template.setValueSerializer(serializer);
        template.setHashKeySerializer(serializer);
        template.setHashValueSerializer(serializer);

        template.afterPropertiesSet();
        return template;
    }

    /**
     * Adapter that bridges the Redis Pub/Sub message into a plain Java method call
     * on {@link MatchEventListener#onMatchEvent(String)}.
     */
    @Bean
    public MessageListenerAdapter matchListenerAdapter(MatchEventListener listener) {
        return new MessageListenerAdapter(listener, "onMatchEvent");
    }

    /**
     * Container that subscribes to the "matchmaking:events" Redis channel and
     * dispatches incoming messages to the registered listener adapter.
     */
    @Bean
    public RedisMessageListenerContainer redisListenerContainer(
            RedisConnectionFactory factory,
            MessageListenerAdapter matchListenerAdapter) {

        RedisMessageListenerContainer container = new RedisMessageListenerContainer();
        container.setConnectionFactory(factory);
        container.addMessageListener(matchListenerAdapter, new PatternTopic("matchmaking:events"));
        return container;
    }
}
