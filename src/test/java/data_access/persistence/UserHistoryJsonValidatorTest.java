package data_access.persistence;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class UserHistoryJsonValidatorTest {

    @TempDir
    Path tempDir;

    private static final String VALID_JSON =
            "{"
                    + "\"schemaVersion\":1,"
                    + "\"days\":[{"
                    + "\"date\":\"2026-11-27\","
                    + "\"schedule\":{\"slots\":["
                    + "{\"id\":\"slot-001\",\"name\":\"Breakfast\"}"
                    + "]},"
                    + "\"plan\":{"
                    + "\"id\":\"plan-001\","
                    + "\"plannedMeals\":[{"
                    + "\"id\":\"meal-001\","
                    + "\"mealSlotId\":\"slot-001\","
                    + "\"portions\":[{"
                    + "\"foodId\":\"food-001\","
                    + "\"foodName\":\"Chicken Breast\","
                    + "\"quantityGrams\":200,"
                    + "\"nutrition\":{"
                    + "\"calories\":330,"
                    + "\"protein\":62,"
                    + "\"carbs\":0,"
                    + "\"fat\":7.2"
                    + "}"
                    + "}]"
                    + "}]"
                    + "},"
                    + "\"foodLog\":null"
                    + "}]"
                    + "}";

    private void validate(String json) throws IOException {

        JsonElement document = JsonParser.parseString(json);

        UserHistoryJsonValidator.validate(document);
    }

    @Test
    void testValidEmptyHistoryIsAccepted() {

        assertDoesNotThrow(() ->
                validate("{\"schemaVersion\":1,\"days\":[]}"));
    }

    @Test
    void testValidCompleteHistoryIsAccepted() {

        assertDoesNotThrow(() -> validate(VALID_JSON));
    }

    @Test
    void testStringSchemaVersionIsRejected() {

        assertThrows(IOException.class, () ->
                validate(VALID_JSON.replace(
                        "\"schemaVersion\":1",
                        "\"schemaVersion\":\"1\"")));
    }

    @Test
    void testFractionalSchemaVersionIsRejected() {

        assertThrows(IOException.class, () ->
                validate(VALID_JSON.replace(
                        "\"schemaVersion\":1",
                        "\"schemaVersion\":1.5")));
    }

    @Test
    void testRootArrayIsRejected() {

        assertThrows(IOException.class, () ->
                validate("[]"));
    }

    @Test
    void testNonArrayDaysIsRejected() {

        assertThrows(IOException.class, () ->
                validate("{\"schemaVersion\":1,\"days\":{}}"));
    }

    @Test
    void testNumericDateIsRejected() {

        assertThrows(IOException.class, () ->
                validate(VALID_JSON.replace(
                        "\"date\":\"2026-11-27\"",
                        "\"date\":20261127")));
    }

    @Test
    void testNumericSlotIdIsRejected() {

        assertThrows(IOException.class, () ->
                validate(VALID_JSON.replace(
                        "\"id\":\"slot-001\"",
                        "\"id\":123")));
    }

    @Test
    void testBooleanSlotNameIsRejected() {

        assertThrows(IOException.class, () ->
                validate(VALID_JSON.replace(
                        "\"name\":\"Breakfast\"",
                        "\"name\":true")));
    }

    @Test
    void testStringQuantityIsRejected() {

        assertThrows(IOException.class, () ->
                validate(VALID_JSON.replace(
                        "\"quantityGrams\":200",
                        "\"quantityGrams\":\"200\"")));
    }

    @Test
    void testStringCaloriesAreRejected() {

        assertThrows(IOException.class, () ->
                validate(VALID_JSON.replace(
                        "\"calories\":330",
                        "\"calories\":\"330\"")));
    }

    @Test
    void testBooleanNutritionValueIsRejected() {

        assertThrows(IOException.class, () ->
                validate(VALID_JSON.replace(
                        "\"protein\":62",
                        "\"protein\":true")));
    }

    @Test
    void testMissingNutritionFieldIsRejected() {

        assertThrows(IOException.class, () ->
                validate(VALID_JSON.replace(
                        ",\"fat\":7.2", "")));
    }

    @Test
    void testNonFiniteNutritionValueIsRejected() {

        assertThrows(IOException.class, () ->
                validate(VALID_JSON.replace(
                        "\"calories\":330",
                        "\"calories\":1e400")));
    }

    @Test
    void testPlanWithoutScheduleIsRejected() {

        String json = "{"
                + "\"schemaVersion\":1,"
                + "\"days\":[{"
                + "\"date\":\"2026-11-27\","
                + "\"plan\":{"
                + "\"id\":\"plan-001\","
                + "\"plannedMeals\":[]"
                + "}"
                + "}]"
                + "}";

        assertThrows(IOException.class, () ->
                validate(json));
    }

    @Test
    void testActualOnlyLogIsAccepted() {

        String json = "{"
                + "\"schemaVersion\":1,"
                + "\"days\":[{"
                + "\"date\":\"2026-11-27\","
                + "\"schedule\":null,"
                + "\"plan\":null,"
                + "\"foodLog\":{"
                + "\"id\":\"log-001\","
                + "\"recordedMeals\":[]"
                + "}"
                + "}]"
                + "}";

        assertDoesNotThrow(() -> validate(json));
    }

    @Test
    void testStorageRejectsIncorrectFieldTypes()
            throws IOException {

        Path file = tempDir.resolve("user_history.json");

        String invalid = VALID_JSON.replace(
                "\"quantityGrams\":200",
                "\"quantityGrams\":\"200\"");

        Files.writeString(file, invalid);

        UserHistoryJsonStorage storage =
                new UserHistoryJsonStorage(file);

        assertThrows(IOException.class, storage::load);

        assertEquals(invalid, Files.readString(file));
    }
}
