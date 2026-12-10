package com.tiniri.mmo.world;

import java.util.LinkedHashMap;
import java.util.Map;

import tools.jackson.databind.json.JsonMapper;

/** JSON builders for outbound protocol messages. */
public final class Messages {

    private static final JsonMapper MAPPER = JsonMapper.builder().build();

    private Messages() {
    }

    public static JsonMapper mapper() {
        return MAPPER;
    }

    /** Builds a message from alternating key/value arguments. */
    public static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put((String) kv[i], kv[i + 1]);
        }
        return m;
    }

    public static String json(Object o) {
        return MAPPER.writeValueAsString(o);
    }

    public static String of(Object... kv) {
        return json(map(kv));
    }

    public static String error(String code, String message) {
        return of("t", "ERROR", "code", code, "message", message);
    }

    public static double r3(double v) {
        return Math.round(v * 1000.0) / 1000.0;
    }
}
