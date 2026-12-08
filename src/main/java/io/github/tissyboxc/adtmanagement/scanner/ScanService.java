package io.github.tissyboxc.adtmanagement.scanner;

import io.github.tissyboxc.adtmanagement.core.AdtResult;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.minecraft.server.MinecraftServer;

/**
 * Server-exposed scanner API. Commands, GUI packets and automation all call
 * this interface instead of running scans themselves.
 */
public interface ScanService {
    CompletableFuture<AdtResult<ScanSummary>> scanAsync(MinecraftServer server, ScanFilter filter);

    Optional<ScanSummary> latest();

    List<ScanSummary> list(int limit);

    Optional<String> latestSummaryText();

    boolean isScanning();
}
