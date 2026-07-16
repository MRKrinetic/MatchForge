package com.matchmaker.util;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Thin wrapper around Jackson's {@link ObjectMapper} for convenience.
 *
 * All serialisation/deserialisation in the engine goes through this utility so that
 * a single ObjectMapper instance (with its Spring-configured settings, e.g. snake_case)
 * is reused everywhere.
 */
@Component
public class JsonUtil {

    private static final Logger log = LoggerFactory.getLogger(JsonUtil.class);

    private final ObjectMapper objectMapper;

    public JsonUtil(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * Serialises an object to a JSON string.
     *
     * @param obj the object to serialise
     * @return JSON string, or empty if serialisation fails
     */
    public Optional<String> toJson(Object obj) {
        try {
            return Optional.of(objectMapper.writeValueAsString(obj));
        } catch (JsonProcessingException e) {
            log.error("[JsonUtil] Failed to serialise {}: {}", obj.getClass().getSimpleName(), e.getMessage());
            return Optional.empty();
        }
    }

    /**
     * Deserialises a JSON string into the given type.
     *
     * @param json  the JSON string
     * @param clazz the target class
     * @return Optional containing the deserialised object, or empty on failure
     */
    public <T> Optional<T> fromJson(String json, Class<T> clazz) {
        try {
            return Optional.of(objectMapper.readValue(json, clazz));
        } catch (JsonProcessingException e) {
            log.error("[JsonUtil] Failed to deserialise to {}: {}", clazz.getSimpleName(), e.getMessage());
            return Optional.empty();
        }
    }
}
