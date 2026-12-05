package data_access.persistence;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.Strictness;
import com.google.gson.JsonElement;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Objects;

/**
 * Handles JSON file operations for user history persistence.
 *
 * Loads existing history and saves updated data using
 * atomic file replacement to protect previously saved records.
 */
public final class UserHistoryJsonStorage {

    private static final int SCHEMA_VERSION = 1;

    private final Path filePath;
    private final Gson gson;

    /**
     * Creates storage for the specified JSON file.
     *
     * @param filePath location of the user history JSON file
     */
    public UserHistoryJsonStorage(Path filePath) {
        this.filePath = Objects.requireNonNull(filePath)
                .toAbsolutePath().normalize();

        this.gson = new GsonBuilder()
                .setPrettyPrinting()
                .serializeNulls()
                .setStrictness(Strictness.STRICT)
                .create();
    }

    /**
     * Loads user history from the JSON file.
     *
     * A missing file represents an empty repository.
     * Invalid files are rejected without being overwritten.
     *
     * @return loaded user history data
     * @throws IOException if the file cannot be loaded
     */
    public synchronized UserHistoryJsonData load()
            throws IOException {

        if (Files.notExists(filePath)) {
            return createEmptyData();
        }

        try (Reader reader = Files.newBufferedReader(
                filePath, StandardCharsets.UTF_8)) {

            JsonElement document = gson.fromJson(
                    reader, JsonElement.class);

            UserHistoryJsonValidator.validate(document);

            UserHistoryJsonData data = gson.fromJson(
                    document, UserHistoryJsonData.class);

            validateStructure(data);

            return data;

        } catch (RuntimeException exception) {
            throw new IOException(
                    "Invalid user history JSON file.",
                    exception);
        }
    }

    /**
     * Saves user history through atomic file replacement.
     *
     * The existing file is replaced only after the new
     * JSON content has been successfully written.
     *
     * @param data user history data to save
     * @throws IOException if persistence fails
     */
    public synchronized void save(UserHistoryJsonData data)
            throws IOException {

        validateStructure(data);

        UserHistoryJsonValidator.validate(
                gson.toJsonTree(data));

        Path parent = filePath.getParent();
        Files.createDirectories(parent);

        Path temporaryFile = Files.createTempFile(
                parent, "user-history-", ".tmp");

        try {
            try (Writer writer = Files.newBufferedWriter(
                    temporaryFile, StandardCharsets.UTF_8)) {

                gson.toJson(data, writer);
            }

            Files.move(
                    temporaryFile,
                    filePath,
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
            );

        } catch (IOException exception) {

            cleanupTemporaryFile(temporaryFile, exception);
            throw exception;

        } catch (RuntimeException exception) {

            IOException failure = new IOException(
                    "Unable to serialize user history.",
                    exception);

            cleanupTemporaryFile(temporaryFile, failure);
            throw failure;
        }
    }

    /**
     * Removes a temporary file after a failed save without
     * masking the original persistence error.
     *
     * @param temporaryFile temporary file to remove
     * @param failure original persistence failure
     */
    private static void cleanupTemporaryFile(
            Path temporaryFile,
            IOException failure) {

        try {
            Files.deleteIfExists(temporaryFile);

        } catch (IOException | RuntimeException cleanupFailure) {
            failure.addSuppressed(cleanupFailure);
        }
    }

    /**
     * Creates an empty user history data structure.
     *
     * @return empty user history with the current schema version
     */
    public static UserHistoryJsonData createEmptyData() {
        UserHistoryJsonData data = new UserHistoryJsonData();

        data.schemaVersion = SCHEMA_VERSION;
        data.days = new ArrayList<>();

        return data;
    }

    /**
     * Validates the top-level JSON structure.
     *
     * Domain-level validation is handled separately
     * by the mapper and repository.
     */
    private static void validateStructure(
            UserHistoryJsonData data) throws IOException {

        if (data == null) {
            throw new IOException(
                    "User history data cannot be null.");
        }

        if (data.schemaVersion == null
                || data.schemaVersion != SCHEMA_VERSION) {

            throw new IOException(
                    "Unsupported user history schema version.");
        }

        if (data.days == null) {
            throw new IOException(
                    "User history day list is missing.");
        }

        for (UserHistoryJsonData.DayData day : data.days) {
            if (day == null) {
                throw new IOException(
                        "User history contains a null day.");
            }
        }
    }
}
