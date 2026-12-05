package data_access.persistence;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.math.BigDecimal;

/**
 * Validates the JSON structure before conversion to persistence DTOs.
 *
 * Prevents Gson from silently converting incompatible field types.
 * Domain-level validation remains the responsibility of the mapper
 * and repository state.
 */
public final class UserHistoryJsonValidator {

    private static final int SCHEMA_VERSION = 1;

    private UserHistoryJsonValidator() {
    }

    /**
     * Validates a complete user history JSON document.
     *
     * @param document JSON document to validate
     * @throws IOException if the document has an invalid structure
     */
    public static void validate(JsonElement document)
            throws IOException {

        JsonObject root = requireObject(
                document, "User history");

        JsonElement version = root.get("schemaVersion");

        if (!isNumber(version)
                || version.getAsBigDecimal().compareTo(
                BigDecimal.valueOf(SCHEMA_VERSION)) != 0) {

            throw new IOException(
                    "Unsupported user history schema version.");
        }

        for (JsonElement day : requireArray(root, "days")) {
            validateDay(requireObject(day, "History day"));
        }
    }

    private static void validateDay(JsonObject day)
            throws IOException {

        requireString(day, "date");

        JsonElement schedule = day.get("schedule");
        JsonElement plan = day.get("plan");
        JsonElement foodLog = day.get("foodLog");

        if (isPresent(schedule) != isPresent(plan)) {
            throw new IOException(
                    "Plan and schedule must exist together.");
        }

        if (isPresent(schedule)) {
            validateSchedule(
                    requireObject(schedule, "Schedule"));
        }

        if (isPresent(plan)) {
            validatePlan(
                    requireObject(plan, "Plan"));
        }

        if (isPresent(foodLog)) {
            validateFoodLog(
                    requireObject(foodLog, "Food log"));
        }
    }

    private static void validateSchedule(JsonObject schedule)
            throws IOException {

        for (JsonElement slot : requireArray(schedule, "slots")) {

            JsonObject slotObject = requireObject(
                    slot, "Meal slot");

            requireString(slotObject, "id");
            requireString(slotObject, "name");
        }
    }

    private static void validatePlan(JsonObject plan)
            throws IOException {

        requireString(plan, "id");

        for (JsonElement meal :
                requireArray(plan, "plannedMeals")) {

            validateMeal(
                    requireObject(meal, "Planned meal"),
                    false);
        }
    }

    private static void validateFoodLog(JsonObject foodLog)
            throws IOException {

        requireString(foodLog, "id");

        if (foodLog.has("actualSlots")) {

            for (JsonElement slot :
                    requireArray(foodLog, "actualSlots")) {

                JsonObject slotObject = requireObject(
                        slot, "Actual meal slot");

                requireString(slotObject, "id");
                requireString(slotObject, "name");
            }
        }

        for (JsonElement meal :
                requireArray(foodLog, "recordedMeals")) {

            validateMeal(
                    requireObject(meal, "Recorded meal"),
                    true);
        }
    }

    private static void validateMeal(
            JsonObject meal, boolean recorded)
            throws IOException {

        requireString(meal, "id");
        requireString(meal, "mealSlotId");

        if (recorded) {
            requireString(meal, "consumedAt");
        }

        for (JsonElement portion :
                requireArray(meal, "portions")) {

            validatePortion(
                    requireObject(portion, "Food portion"));
        }
    }

    private static void validatePortion(JsonObject portion)
            throws IOException {

        requireString(portion, "foodId");
        requireString(portion, "foodName");

        requireNumber(portion, "quantityGrams");

        JsonObject nutrition = requireObject(
                portion.get("nutrition"), "Nutrition");

        requireNumber(nutrition, "calories");
        requireNumber(nutrition, "protein");
        requireNumber(nutrition, "carbs");
        requireNumber(nutrition, "fat");
    }

    private static JsonObject requireObject(
            JsonElement element, String name)
            throws IOException {

        if (element == null || !element.isJsonObject()) {
            throw new IOException(
                    "Expected a JSON object for " + name + ".");
        }

        return element.getAsJsonObject();
    }

    private static Iterable<JsonElement> requireArray(
            JsonObject object, String name)
            throws IOException {

        JsonElement element = object.get(name);

        if (element == null || !element.isJsonArray()) {
            throw new IOException(
                    "Expected a JSON array for " + name + ".");
        }

        return element.getAsJsonArray();
    }

    private static void requireString(
            JsonObject object, String name)
            throws IOException {

        JsonElement element = object.get(name);

        if (element == null
                || !element.isJsonPrimitive()
                || !element.getAsJsonPrimitive().isString()) {

            throw new IOException(
                    "Expected a string for " + name + ".");
        }
    }

    private static void requireNumber(
            JsonObject object, String name)
            throws IOException {

        JsonElement element = object.get(name);

        if (!isNumber(element)) {
            throw new IOException(
                    "Expected a number for " + name + ".");
        }

        if (!Double.isFinite(element.getAsDouble())) {
            throw new IOException(
                    "Expected a finite number for " + name + ".");
        }
    }

    private static boolean isNumber(JsonElement element) {

        return element != null
                && element.isJsonPrimitive()
                && element.getAsJsonPrimitive().isNumber();
    }

    private static boolean isPresent(JsonElement element) {

        return element != null && !element.isJsonNull();
    }
}