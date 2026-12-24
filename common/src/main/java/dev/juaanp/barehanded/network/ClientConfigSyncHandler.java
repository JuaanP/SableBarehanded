package dev.juaanp.barehanded.network;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import dev.juaanp.barehanded.Constants;
import dev.juaanp.barehanded.config.ServerConfig;
import dev.juaanp.barehanded.util.GrabSessionHelper;

public class ClientConfigSyncHandler {
private static final Gson GSON = new Gson();

public static void applyServerConfig(String json) {
    if (json == null || json.isBlank()) {
        Constants.LOG.warn("Ignoring empty synced server config payload");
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
