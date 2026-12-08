package io.github.tissyboxc.adtmanagement.gui;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Append-only, bounded audit trail used by the management GUI and commands.
 * The file is world-scoped so copying a world keeps its operational history.
 */
public final class GuiAuditLog {
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final long MAX_BYTES = 2L * 1024L * 1024L;
    private static final int TAIL_WINDOW_BYTES = 256 * 1024;
    private static final Logger LOGGER = LoggerFactory.getLogger("ADTManagement-Audit");
    private final Path file;

    public GuiAuditLog(MinecraftServer server) {
        this.file = server.getWorldPath(LevelResource.ROOT)
                .resolve("adtmanagement")
                .resolve("audit")
                .resolve("events.jsonl");
    }

    public synchronized void append(String actor, String action, String target, boolean ok, String message) {
        JsonObject entry = new JsonObject();
        entry.addProperty("time", Instant.now().toString());
        entry.addProperty("actor", actor == null ? "" : actor);
        entry.addProperty("action", action == null ? "" : action);
        entry.addProperty("target", target == null ? "" : target);
        entry.addProperty("ok", ok);
        entry.addProperty("message", message == null ? "" : message);
        try {
            Files.createDirectories(file.getParent());
            rotateIfNeeded();
            Files.writeString(
                    file,
                    GSON.toJson(entry) + System.lineSeparator(),
                    StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.APPEND
            );
        } catch (IOException error) {
            // Audit must never turn a successful gameplay action into a failure,
            // but a silently broken trail is worse than a noisy one: log once per failure.
            LOGGER.warn("Could not append audit entry to {} (action={}, target={})",
                    file, action, target, error);
        }
    }

    /**
     * Keeps the trail bounded: when the file grows past the limit it is replaced by
     * its most recent half. Rotation happens on the write path only, so a reader
     * never observes a truncated file.
     */
    private void rotateIfNeeded() throws IOException {
        if (!Files.isRegularFile(file) || Files.size(file) <= MAX_BYTES) {
            return;
        }
        Path previous = file.resolveSibling(file.getFileName() + ".1");
        Files.move(file, previous, StandardCopyOption.REPLACE_EXISTING);
        LOGGER.info("Rotated audit trail {} to {}", file, previous);
    }

    public synchronized List<AuditEntry> recent(int limit) {
        int bounded = Math.max(1, Math.min(limit, 500));
        if (!Files.isRegularFile(file)) {
            return List.of();
        }
        try {
            List<String> lines = readTailLines();
            List<AuditEntry> result = new ArrayList<>();
            for (int index = lines.size() - 1; index >= 0 && result.size() < bounded; index--) {
                String line = lines.get(index);
                if (line.isBlank()) {
                    continue;
                }
                try {
                    JsonObject object = GSON.fromJson(line, JsonObject.class);
                    if (object != null) {
                        result.add(new AuditEntry(
                                string(object, "time"),
                                string(object, "actor"),
                                string(object, "action"),
                                string(object, "target"),
                                object.has("ok") && object.get("ok").getAsBoolean(),
                                string(object, "message")
                        ));
                    }
                } catch (RuntimeException ignored) {
                }
            }
            return List.copyOf(result);
        } catch (IOException error) {
            LOGGER.warn("Could not read audit trail {}", file, error);
            return List.of();
        }
    }

    /**
     * Reads only the trailing window of the file instead of loading the whole trail.
     * A partial first line (when the window starts mid-record) is dropped.
     */
    private List<String> readTailLines() throws IOException {
        try (RandomAccessFile handle = new RandomAccessFile(file.toFile(), "r")) {
            long length = handle.length();
            long start = Math.max(0L, length - TAIL_WINDOW_BYTES);
            handle.seek(start);
            byte[] buffer = new byte[(int) (length - start)];
            handle.readFully(buffer);
            String text = new String(buffer, StandardCharsets.UTF_8);
            List<String> lines = new ArrayList<>(List.of(text.split("\\R", -1)));
            if (start > 0L && !lines.isEmpty()) {
                lines.removeFirst();
            }
            while (!lines.isEmpty() && lines.getLast().isBlank()) {
                lines.removeLast();
            }
            return lines;
        }
    }

    private static String string(JsonObject object, String key) {
        return object.has(key) && !object.get(key).isJsonNull() ? object.get(key).getAsString() : "";
    }

    public record AuditEntry(
            String time,
            String actor,
            String action,
            String target,
            boolean ok,
            String message
    ) {
        public static final List<AuditEntry> EMPTY = Collections.emptyList();
    }
}
