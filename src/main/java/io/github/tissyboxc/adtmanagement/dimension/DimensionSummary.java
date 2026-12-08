package io.github.tissyboxc.adtmanagement.dimension;

/**
 * Read-only view of one dynamic dimension descriptor.
 * <p>
 * {@code loadError} is empty for a healthy record. It is non-empty when the
 * descriptor exists on disk but the dimension could not be restored, so callers
 * (commands, GUI) can show it as unavailable instead of "saved/ready". This
 * record is not part of any network payload; the GUI maps it onto
 * {@code net/GuiField} values, so adding a component does not change a codec.
 */
public record DimensionSummary(
        String id,
        String templateId,
        String displayName,
        boolean loaded,
        String generatorType,
        int biomeCount,
        boolean spawnFilterEnabled,
        int playerCount,
        String generatorHash,
        String path,
        String loadError,
        boolean builtin
) {
    public DimensionSummary {
        loadError = loadError == null ? "" : loadError;
    }

    /**
     * Backwards-compatible constructor for the pre-{@code builtin} shape.
     */
    public DimensionSummary(
            String id,
            String templateId,
            String displayName,
            boolean loaded,
            String generatorType,
            int biomeCount,
            boolean spawnFilterEnabled,
            int playerCount,
            String generatorHash,
            String path,
            String loadError
    ) {
        this(id, templateId, displayName, loaded, generatorType, biomeCount,
                spawnFilterEnabled, playerCount, generatorHash, path, loadError, false);
    }

    /**
     * Backwards-compatible constructor for the pre-{@code loadError} shape.
     */
    public DimensionSummary(
            String id,
            String templateId,
            String displayName,
            boolean loaded,
            String generatorType,
            int biomeCount,
            boolean spawnFilterEnabled,
            int playerCount,
            String generatorHash,
            String path
    ) {
        this(id, templateId, displayName, loaded, generatorType, biomeCount,
                spawnFilterEnabled, playerCount, generatorHash, path, "", false);
    }

    /** {@return true when the descriptor exists but restoring the dimension failed} */
    public boolean loadFailed() {
        return !loadError.isBlank();
    }

    /** {@return true when the dimension is loaded and did not fail to restore} */
    public boolean available() {
        return loaded && !loadFailed();
    }

    /** {@return true when this row describes a built-in server level (overworld, nether, end, mod levels)} */
    public boolean isBuiltin() {
        return builtin;
    }
}
