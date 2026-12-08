package io.github.tissyboxc.adtmanagement.dimension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import io.github.tissyboxc.adtmanagement.core.AdtResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class DimensionDeleteTest {
    @TempDir
    Path temporary;

    @Test
    void forcedStateSidecarIsNotTreatedAsADimensionDescriptor() throws IOException {
        Path descriptor = temporary.resolve("adt/arena.json");
        Path forcedState = temporary.resolve("adt/arena-forced.json");
        Path unrelated = temporary.resolve("adt/notes.txt");
        Files.createDirectories(descriptor.getParent());
        Files.writeString(descriptor, "{}");
        Files.writeString(forcedState, "{}");
        Files.writeString(unrelated, "{}");

        assertTrue(DynamicDimensionService.isDimensionDescriptor(descriptor));
        assertFalse(DynamicDimensionService.isDimensionDescriptor(forcedState));
        assertFalse(DynamicDimensionService.isDimensionDescriptor(unrelated));
        assertFalse(DynamicDimensionService.isDimensionDescriptor(null));
    }

    @Test
    void deletionIsRejectedWhenAnOnlinePlayerRespawnsInTheTarget() {
        AdtResult<String> result = DynamicDimensionService.checkDeletionPolicy(
                "adt:arena",
                List.of(
                        new DynamicDimensionService.PlayerRespawnView("Alice", "adt:arena"),
                        new DynamicDimensionService.PlayerRespawnView("Bob", "minecraft:overworld")
                ),
                List.of()
        );

        assertTrue(result.isFailure());
        assertEquals("respawn_bound", result.errorCode());
        assertTrue(result.errorMessage().contains("Alice"));
        assertFalse(result.errorMessage().contains("Bob"));
    }

    @Test
    void deletionIsRejectedWhenPlayersAreStillInsideTheLevel() {
        AdtResult<String> result = DynamicDimensionService.checkDeletionPolicy(
                "adt:arena",
                List.of(),
                List.of("Carol", "Dave")
        );

        assertTrue(result.isFailure());
        assertEquals("players_present", result.errorCode());
        assertTrue(result.errorMessage().contains("Carol"));
        assertTrue(result.errorMessage().contains("Dave"));
    }

    @Test
    void deletionPolicySucceedsWhenNobodyIsBoundOrInside() {
        AdtResult<String> result = DynamicDimensionService.checkDeletionPolicy(
                "adt:arena",
                List.of(new DynamicDimensionService.PlayerRespawnView("Alice", "minecraft:overworld")),
                List.of()
        );

        assertTrue(result.isSuccess());
        assertEquals("adt:arena", result.value());
    }

    @Test
    void residualDescriptorAndDataPathsAreReportedAsPartialDelete() throws IOException {
        Path descriptor = temporary.resolve("templates/adt/arena.json");
        Path forcedState = temporary.resolve("world/adtmanagement/dimensions/adt/arena-forced.json");
        Path dataRoot = temporary.resolve("world/dimensions/adt/arena");
        Files.createDirectories(descriptor.getParent());
        Files.writeString(descriptor, "{}");
        Files.createDirectories(forcedState.getParent());
        Files.writeString(forcedState, "{}");
        Files.createDirectories(dataRoot.resolve("region"));
        Files.writeString(dataRoot.resolve("region/r.0.0.mca"), "chunk");

        List<String> residual = DynamicDimensionService.residualDeletionPaths(
                descriptor,
                forcedState,
                dataRoot,
                true
        );

        assertEquals(3, residual.size());
        assertTrue(residual.get(0).endsWith("arena.json"));
        assertTrue(residual.get(1).endsWith("arena-forced.json"));
        assertTrue(residual.get(2).endsWith("arena"));
    }

    @Test
    void residualPathsAreEmptyAfterCleanup() throws IOException {
        Path descriptor = temporary.resolve("templates/adt/arena.json");
        Path forcedState = temporary.resolve("world/adtmanagement/dimensions/adt/arena-forced.json");
        Path dataRoot = temporary.resolve("world/dimensions/adt/arena");
        Files.createDirectories(descriptor.getParent());
        Files.writeString(descriptor, "{}");
        Files.createDirectories(forcedState.getParent());
        Files.writeString(forcedState, "{}");
        Files.createDirectories(dataRoot);
        Files.delete(descriptor);
        Files.delete(forcedState);
        Files.delete(dataRoot);

        assertTrue(DynamicDimensionService.residualDeletionPaths(
                descriptor,
                forcedState,
                dataRoot,
                true
        ).isEmpty());
    }

    @Test
    void dimensionDataPathTargetsOnlyTheDimensionSubtree() {
        Path world = temporary.resolve("world");

        Path target = DynamicDimensionService.dimensionDataPath(world, "adt:arena/nested");
        Path sibling = DynamicDimensionService.dimensionDataPath(world, "adt:other");

        assertEquals(world.resolve("dimensions/adt/arena/nested").normalize(), target);
        assertEquals(world.resolve("dimensions/adt/other").normalize(), sibling);
        assertFalse(target.equals(world.resolve("dimensions")));
        assertFalse(target.startsWith(sibling));
    }
}
