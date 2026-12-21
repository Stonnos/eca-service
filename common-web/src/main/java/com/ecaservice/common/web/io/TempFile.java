package com.ecaservice.common.web.io;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;

/**
 * Auto-closeable wrapper for a temporary JSON file.
 * Creates the file in the system temporary directory (e.g., /tmp in containers)
 * and deletes it quietly upon exiting the try-with-resources block.
 */
public final class TempFile implements AutoCloseable {

    private final Path path;

    private TempFile(Path path) {
        this.path = Objects.requireNonNull(path, "Temporary file path must not be null");
    }

    /**
     * Returns the {@link Path} to the temporary file.
     *
     * @return the file path
     */
    public Path getPath() {
        return path;
    }

    /**
     * Creates an empty temporary JSON file with the specified prefix.
     *
     * @param prefix    - the prefix string to be used in generating the file's name
     * @param extension - file extension
     * @return a new {@link TempFile} instance
     * @throws IOException if an I/O error occurs or the temporary-file directory does not exist
     */
    public static TempFile create(String prefix, String extension) throws IOException {
        Path tempPath = Files.createTempFile(prefix, extension);
        return new TempFile(tempPath);
    }

    /**
     * Quietly deletes the temporary file when exiting the try-with-resources block.
     */
    @Override
    public void close() throws IOException {
        Files.deleteIfExists(path);
    }
}