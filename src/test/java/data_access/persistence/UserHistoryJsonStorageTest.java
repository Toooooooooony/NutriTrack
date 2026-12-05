package data_access.persistence;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class UserHistoryJsonStorageTest {

    @TempDir
    Path tempDir;

    private Path getFilePath() {
        return tempDir.resolve("user_history.json");
    }

    private UserHistoryJsonData createSampleData() {
        UserHistoryJsonData data =
                UserHistoryJsonStorage.createEmptyData();

        UserHistoryJsonData.DayData day =
                new UserHistoryJsonData.DayData();

        day.date = "2026-11-27";

        data.days.add(day);

        return data;
    }

    @Test
    void testMissingFileReturnsEmptyHistory() throws IOException {
        UserHistoryJsonStorage storage =
                new UserHistoryJsonStorage(getFilePath());

        UserHistoryJsonData data = storage.load();

        assertEquals(Integer.valueOf(1), data.schemaVersion);
        assertTrue(data.days.isEmpty());
        assertFalse(Files.exists(getFilePath()));
    }

    @Test
    void testSaveCreatesJsonFile() throws IOException {
        UserHistoryJsonStorage storage =
                new UserHistoryJsonStorage(getFilePath());

        storage.save(createSampleData());

        assertTrue(Files.exists(getFilePath()));
        assertTrue(Files.size(getFilePath()) > 0);
    }

    @Test
    void testDataSurvivesReload() throws IOException {
        UserHistoryJsonStorage firstStorage =
                new UserHistoryJsonStorage(getFilePath());

        firstStorage.save(createSampleData());

        UserHistoryJsonStorage secondStorage =
                new UserHistoryJsonStorage(getFilePath());

        UserHistoryJsonData restored = secondStorage.load();

        assertEquals(Integer.valueOf(1), restored.schemaVersion);
        assertEquals(1, restored.days.size());
        assertEquals("2026-11-27", restored.days.get(0).date);
    }

    @Test
    void testSaveCreatesParentDirectories() throws IOException {
        Path nestedPath = tempDir.resolve(
                "data/history/user_history.json");

        UserHistoryJsonStorage storage =
                new UserHistoryJsonStorage(nestedPath);

        storage.save(createSampleData());

        assertTrue(Files.exists(nestedPath));
    }

    @Test
    void testSaveReplacesPreviousData() throws IOException {
        UserHistoryJsonStorage storage =
                new UserHistoryJsonStorage(getFilePath());

        storage.save(createSampleData());

        UserHistoryJsonData updated = createSampleData();
        updated.days.get(0).date = "2026-11-28";

        storage.save(updated);

        UserHistoryJsonData restored = storage.load();

        assertEquals(1, restored.days.size());
        assertEquals("2026-11-28", restored.days.get(0).date);
    }

    @Test
    void testMalformedJsonIsRejected() throws IOException {
        String malformed = "{ invalid json";

        Files.writeString(getFilePath(), malformed);

        UserHistoryJsonStorage storage =
                new UserHistoryJsonStorage(getFilePath());

        assertThrows(IOException.class, storage::load);

        assertEquals(malformed, Files.readString(getFilePath()));
    }

    @Test
    void testMissingSchemaVersionIsRejected() throws IOException {
        Files.writeString(getFilePath(),
                "{\"days\":[]}");

        UserHistoryJsonStorage storage =
                new UserHistoryJsonStorage(getFilePath());

        assertThrows(IOException.class, storage::load);
    }

    @Test
    void testUnsupportedSchemaVersionIsRejected() throws IOException {
        Files.writeString(getFilePath(),
                "{\"schemaVersion\":99,\"days\":[]}");

        UserHistoryJsonStorage storage =
                new UserHistoryJsonStorage(getFilePath());

        assertThrows(IOException.class, storage::load);
    }

    @Test
    void testMissingDayListIsRejected() throws IOException {
        Files.writeString(getFilePath(),
                "{\"schemaVersion\":1}");

        UserHistoryJsonStorage storage =
                new UserHistoryJsonStorage(getFilePath());

        assertThrows(IOException.class, storage::load);
    }

    @Test
    void testNullDayIsRejected() throws IOException {
        Files.writeString(getFilePath(),
                "{\"schemaVersion\":1,\"days\":[null]}");

        UserHistoryJsonStorage storage =
                new UserHistoryJsonStorage(getFilePath());

        assertThrows(IOException.class, storage::load);
    }

    @Test
    void testInvalidSavePreservesExistingFile() throws IOException {
        UserHistoryJsonStorage storage =
                new UserHistoryJsonStorage(getFilePath());

        storage.save(createSampleData());

        String originalContent =
                Files.readString(getFilePath());

        UserHistoryJsonData invalid = createSampleData();
        invalid.schemaVersion = 99;

        assertThrows(IOException.class,
                () -> storage.save(invalid));

        assertEquals(originalContent,
                Files.readString(getFilePath()));
    }

    @Test
    void testWriteFailureIsReported() throws IOException {
        Path blockedParent = tempDir.resolve("blocked");

        Files.writeString(blockedParent, "Not a directory");

        Path invalidPath =
                blockedParent.resolve("user_history.json");

        UserHistoryJsonStorage storage =
                new UserHistoryJsonStorage(invalidPath);

        assertThrows(IOException.class,
                () -> storage.save(createSampleData()));

        assertEquals("Not a directory",
                Files.readString(blockedParent));
    }

    @Test
    void testTemporaryFileIsRemovedAfterSaving() throws IOException {
        UserHistoryJsonStorage storage =
                new UserHistoryJsonStorage(getFilePath());

        storage.save(createSampleData());

        try (var files = Files.list(tempDir)) {
            assertEquals(1L, files.count());
        }

        assertTrue(Files.exists(getFilePath()));
    }
}
