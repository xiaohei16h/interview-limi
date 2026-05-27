package com.example.logistics.provider;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/**
 * Shared {@code auth_json} parser used by every provider. Returns {@code null} on any failure
 * (null/blank input, malformed JSON, non-map shape) so callers can treat parse failure and
 * missing keys uniformly.
 *
 * <p>Each provider defines its own key set on top of the resulting map — there is no global
 * schema for {@code auth_json}.
 */
public final class AuthJsons {

    private static final Logger log = LoggerFactory.getLogger(AuthJsons.class);

    /**
     * Vanilla ObjectMapper — {@code auth_json} is plain {@code Map<String,String>} so the
     * application's Spring-managed ObjectMapper (with any custom modules) is not required.
     */
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private static final TypeReference<Map<String, String>> MAP_TYPE =
            new TypeReference<>() {};

    private AuthJsons() {
    }

    /**
     * @return parsed map, or {@code null} if the input is blank, malformed, or not an object.
     */
    public static Map<String, String> parse(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            return MAPPER.readValue(json, MAP_TYPE);
        } catch (Exception e) {
            log.debug("auth json parse failed: {}", e.getMessage());
            return null;
        }
    }
}
