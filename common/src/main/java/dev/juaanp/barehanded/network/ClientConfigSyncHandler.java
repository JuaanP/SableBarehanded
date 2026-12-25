package dev.juaanp.barehanded.network;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import dev.juaanp.barehanded.Constants;
import dev.juaanp.barehanded.config.ServerConfig;
import dev.juaanp.barehanded.util.GrabSessionHelper;

/**
 * Applies server-synchronized configuration JSON on the client with validation and sanitization.
 */
public class ClientConfigSyncHandler {
    private static final Gson GSON = new Gson();

    /**
     * Parses, validates, sanitizes, and applies a synced server configuration JSON payload.
     * Clears {@link GrabSessionHelper} caches after updating {@link ServerConfig#INSTANCE}.
     *
     * @param json the JSON string received from the server
     */
    public static void applyServerConfig(String json) {
        if (json == null || json.isBlank()) {
            Constants.LOG.warn("Ignoring empty synced server config payload");
            return;
        }
        if (json.length() > UpdateServerConfigPacket.MAX_JSON_LENGTH) {
            Constants.LOG.warn("Ignoring oversized synced server config payload ({} chars)", json.length());
            return;
        }
        try {
            JsonElement parsed = JsonParser.parseString(json);
            if (parsed == null || !parsed.isJsonObject()) {
                Constants.LOG.warn("Ignoring non-object synced server config payload");
                return;
            }
            ServerConfig loaded = GSON.fromJson(parsed, ServerConfig.class);
            if (loaded != null) {
                ServerConfig.INSTANCE = loaded;
                ServerConfig.INSTANCE.sanitize();
                GrabSessionHelper.clearCache();
            }
        } catch (Exception e) {
            Constants.LOG.error("Failed to parse synced server config", e);
        }
    }
}
