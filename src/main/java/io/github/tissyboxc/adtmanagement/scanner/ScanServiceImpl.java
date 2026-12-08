package io.github.tissyboxc.adtmanagement.scanner;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import io.github.tissyboxc.adtmanagement.core.AdtContext;
import io.github.tissyboxc.adtmanagement.core.AdtResult;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;

public final class ScanServiceImpl implements ScanService {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private final AdtContext context;
    private final Logger logger;
    private final RegistryCollector collector;
    private final ScanWriter writer;
    private final ExecutorService writeExecutor;
    private final AtomicBoolean scanning = new AtomicBoolean();
    private volatile ScanSummary latestMemory;

    public ScanServiceImpl(AdtContext context, Logger logger) {
        this.context = context;
        this.logger = logger;
        this.collector = new RegistryCollector(logger);
        this.writer = new ScanWriter(logger);
        this.writeExecutor = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "ADTManagement-Scan-Writer");
            thread.setDaemon(true);
            return thread;
        });
    }

    @Override
    public CompletableFuture<AdtResult<ScanSummary>> scanAsync(MinecraftServer server, ScanFilter filter) {
        CompletableFuture<AdtResult<ScanSummary>> result = new CompletableFuture<>();
        if (!scanning.compareAndSet(false, true)) {
            result.complete(AdtResult.failure("scan_busy", "A registry scan is already running"));
            return result;
        }

        try {
            server.execute(() -> {
                ScanSnapshot snapshot;
                try {
                    snapshot = collector.collect(server, filter);
                } catch (Throwable error) {
                    scanning.set(false);
                    String message = "Registry collection failed: " + describe(error);
                    logger.error(message, error);
                    result.complete(AdtResult.failure("scan_collect_failed", message));
                    return;
                }

                Path worldScanRoot = worldScanRoot(server);
                CompletableFuture.runAsync(() -> {
                    try {
                        ScanSummary summary = writer.write(snapshot, worldScanRoot, context.scanDirectory());
                        latestMemory = summary;
                        result.complete(AdtResult.success(summary));
                    } catch (Throwable error) {
                        String message = "Registry scan write failed: " + describe(error);
                        logger.error(message, error);
                        result.complete(AdtResult.failure("scan_write_failed", message));
                    } finally {
                        scanning.set(false);
                    }
                }, writeExecutor);
            });
        } catch (Throwable error) {
            scanning.set(false);
            result.complete(AdtResult.failure("scan_schedule_failed", "Could not schedule scan: " + describe(error)));
        }
        return result;
    }

    @Override
    public Optional<ScanSummary> latest() {
        if (latestMemory != null) {
            return Optional.of(latestMemory);
        }
        Path latestPath = context.scanDirectory().resolve("latest.txt");
        if (!Files.isRegularFile(latestPath)) {
            return Optional.empty();
        }
        try {
            Path scanDirectory = Path.of(Files.readString(latestPath, StandardCharsets.UTF_8).trim());
            return readSummary(scanDirectory);
        } catch (Throwable error) {
            logger.warn("Could not read latest scan pointer: {}", describe(error));
            return Optional.empty();
        }
    }

    @Override
    public List<ScanSummary> list(int limit) {
        int boundedLimit = Math.max(1, Math.min(limit, 1000));
        Path scans = resolveWorldScanRootFromConfigPointer().orElse(context.scanDirectory());
        if (!Files.isDirectory(scans)) {
            return List.of();
        }
        try (var stream = Files.list(scans)) {
            List<Path> directories = stream
                    .filter(Files::isDirectory)
                    .filter(path -> !path.getFileName().toString().startsWith(".tmp-"))
                    .sorted(Comparator.comparing((Path path) -> path.getFileName().toString()).reversed())
                    .limit(boundedLimit)
                    .toList();
            List<ScanSummary> summaries = new ArrayList<>();
            for (Path directory : directories) {
                readSummary(directory).ifPresent(summaries::add);
            }
            return List.copyOf(summaries);
        } catch (IOException error) {
            logger.warn("Could not list registry scans: {}", describe(error));
            return List.of();
        }
    }

    @Override
    public Optional<String> latestSummaryText() {
        return latest()
                .map(summary -> Path.of(summary.outputPath()).resolve("summary.txt"))
                .filter(Files::isRegularFile)
                .flatMap(path -> {
                    try {
                        return Optional.of(Files.readString(path, StandardCharsets.UTF_8));
                    } catch (IOException error) {
                        logger.warn("Could not read scan summary {}: {}", path, describe(error));
                        return Optional.empty();
                    }
                });
    }

    @Override
    public boolean isScanning() {
        return scanning.get();
    }

    public void autoScan(MinecraftServer server) {
        CompletableFuture.delayedExecutor(3, TimeUnit.SECONDS).execute(() -> {
            if (!server.isRunning()) {
                return;
            }
            scanAsync(server, ScanFilter.ALL).whenComplete((result, error) -> {
                if (error != null) {
                    logger.warn("Automatic registry scan failed: {}", describe(error));
                } else if (result != null && result.isFailure()) {
                    logger.warn("Automatic registry scan failed: {} - {}",
                            result.errorCode(), result.errorMessage());
                }
            });
        });
        logger.info("Automatic full registry scan scheduled three seconds after server start");
    }

    private Optional<ScanSummary> readSummary(Path scanDirectory) {
        Path index = scanDirectory.resolve("index.json");
        if (!Files.isRegularFile(index)) {
            return Optional.empty();
        }
        try {
            return Optional.of(GSON.fromJson(Files.readString(index, StandardCharsets.UTF_8), ScanSummary.class));
        } catch (Throwable error) {
            logger.warn("Could not read scan index {}: {}", index, describe(error));
            return Optional.empty();
        }
    }

    private Optional<Path> resolveWorldScanRootFromConfigPointer() {
        Path latestPath = context.scanDirectory().resolve("latest.txt");
        if (!Files.isRegularFile(latestPath)) {
            return Optional.empty();
        }
        try {
            Path scan = Path.of(Files.readString(latestPath, StandardCharsets.UTF_8).trim());
            return Optional.ofNullable(scan.getParent());
        } catch (Throwable error) {
            return Optional.empty();
        }
    }

    private static Path worldScanRoot(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize()
                .resolve("adtmanagement")
                .resolve("scans");
    }

    private static String describe(Throwable error) {
        String message = error.getMessage();
        return error.getClass().getSimpleName() + (message == null || message.isBlank() ? "" : ": " + message);
    }
}
