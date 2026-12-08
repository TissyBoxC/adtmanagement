package io.github.tissyboxc.adtmanagement.dimension;

import net.minecraft.server.level.progress.ChunkProgressListener;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.jetbrains.annotations.Nullable;

final class NoopProgressListener implements ChunkProgressListener {
    @Override
    public void updateSpawnPos(ChunkPos pos) {
    }

    @Override
    public void onStatusChange(ChunkPos pos, @Nullable ChunkStatus status) {
    }

    @Override
    public void start() {
    }

    @Override
    public void stop() {
    }
}
