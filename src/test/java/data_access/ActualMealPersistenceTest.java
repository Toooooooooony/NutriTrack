package data_access;

import entity.DailyFoodLog;
import entity.DailyMealPlan;
import entity.MealSchedule;
import entity.MealSlot;
import entity.RecordedMeal;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import use_case.actual_meal.ActualMealDataAccessInterface;
import use_case.actual_meal.ActualMealDataAccessException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ActualMealPersistenceTest {

    @TempDir
    Path tempDir;

    private static final LocalDate DATE =
            LocalDate.of(2026, 11, 27);

    private Path historyFile() {
        return tempDir.resolve("user_history.json");
    }

    private JsonUserHistoryDataAccessObject createDao()
            throws IOException {

        return new JsonUserHistoryDataAccessObject(
                historyFile(),
                new InMemoryFoodDataAccessObject());
    }

    private RecordedMeal createMeal() {

        return new RecordedMeal(
                "meal-001",
                "slot-001",
                DATE.atTime(9, 30));
    }

    private DailyFoodLog createLog() {

        return new DailyFoodLog(
                "log-001",
                DATE,
                List.of(
                        new MealSlot("slot-001", "Breakfast"),
                        new MealSlot("slot-002", "Lunch")),
                List.of(createMeal()));
    }

    private void createPlan(
            JsonUserHistoryDataAccessObject dao)
            throws Exception {

        DailyMealPlan plan =
                new DailyMealPlan("plan-001", DATE);

        MealSchedule schedule = new MealSchedule(
                List.of(new MealSlot(
                        "slot-001", "Planned Breakfast")));

        dao.save(plan, schedule);
    }

    private String legacyJson(
            boolean includePlan,
            String actualSlotsField) {

        String plannedData = includePlan
                ? "\"schedule\":{\"slots\":["
                + "{\"id\":\"slot-001\","
                + "\"name\":\"Planned Breakfast\"}]},"
                + "\"plan\":{\"id\":\"plan-001\","
                + "\"plannedMeals\":[]},"
                : "\"schedule\":null,\"plan\":null,";

        return "{"
                + "\"schemaVersion\":1,"
                + "\"days\":[{"
                + "\"date\":\"2026-11-27\","
                + plannedData
                + "\"foodLog\":{"
                + "\"id\":\"log-001\","
                + actualSlotsField
                + "\"recordedMeals\":[{"
                + "\"id\":\"meal-001\","
                + "\"mealSlotId\":\"slot-001\","
                + "\"consumedAt\":\"2026-11-27T09:30:00\","
                + "\"portions\":[]"
                + "}]"
                + "}"
                + "}]"
                + "}";
    }

    // ==================== Actual Slot Persistence ====================

    @Test
    void testActualSlotNamesSurviveRestart()
            throws Exception {

        JsonUserHistoryDataAccessObject dao = createDao();

        dao.saveLog(createLog());

        DailyFoodLog restored =
                createDao().findLogByDate(DATE);

        assertNotNull(restored);

        assertEquals(
                "Breakfast",
                restored.getActualSlotById("slot-001")
                        .getName());

        assertEquals(
                "Lunch",
                restored.getActualSlotById("slot-002")
                        .getName());

        assertEquals(1, restored.getRecordedMeals().size());
    }

    @Test
    void testEmptyActualSlotSurvivesRestart()
            throws Exception {

        createDao().saveLog(createLog());

        DailyFoodLog restored =
                createDao().findLogByDate(DATE);

        assertEquals(2, restored.getActualSlots().size());

        assertNotNull(
                restored.getActualSlotById("slot-002"));

        assertTrue(
                restored.getRecordedMeals().stream()
                        .noneMatch(meal ->
                                meal.getMealSlotId()
                                        .equals("slot-002")));
    }

    @Test
    void testActualSlotDisplayOrderIsPreserved()
            throws Exception {

        createDao().saveLog(createLog());

        DailyFoodLog restored =
                createDao().findLogByDate(DATE);

        assertEquals(
                "slot-001",
                restored.getActualSlots().get(0).getId());

        assertEquals(
                "slot-002",
                restored.getActualSlots().get(1).getId());
    }

    @Test
    void testActualSlotDeletionSurvivesRestart()
            throws Exception {

        JsonUserHistoryDataAccessObject dao = createDao();

        dao.saveLog(createLog());

        DailyFoodLog updated = dao.findLogByDate(DATE);

        assertTrue(updated.removeActualSlot("slot-001"));

        dao.saveLog(updated);

        DailyFoodLog restored =
                createDao().findLogByDate(DATE);

        assertNull(
                restored.getActualSlotById("slot-001"));

        assertNotNull(
                restored.getActualSlotById("slot-002"));

        assertTrue(restored.getRecordedMeals().isEmpty());
    }

    @Test
    void testActualSlotDeletionDoesNotModifyPlan()
            throws Exception {

        JsonUserHistoryDataAccessObject dao = createDao();

        createPlan(dao);
        dao.saveLog(createLog());

        DailyFoodLog updated = dao.findLogByDate(DATE);

        updated.removeActualSlot("slot-001");

        dao.saveLog(updated);

        JsonUserHistoryDataAccessObject restored = createDao();

        assertNotNull(restored.findPlanByDate(DATE));

        MealSchedule schedule =
                restored.findScheduleByPlanId("plan-001");

        assertEquals(
                "Planned Breakfast",
                schedule.getSlotById("slot-001").getName());

        assertNull(
                restored.findLogByDate(DATE)
                        .getActualSlotById("slot-001"));
    }

    @Test
    void testPlannedSlotRenameDoesNotModifyActualName()
            throws Exception {

        JsonUserHistoryDataAccessObject dao = createDao();

        createPlan(dao);
        dao.saveLog(createLog());

        MealSchedule updatedSchedule = new MealSchedule(
                List.of(new MealSlot(
                        "slot-001", "Renamed Breakfast")));

        dao.saveUpdatedPlanAndSchedule(
                dao.findPlanByDate(DATE),
                updatedSchedule);

        JsonUserHistoryDataAccessObject restored = createDao();

        assertEquals(
                "Breakfast",
                restored.findLogByDate(DATE)
                        .getActualSlotById("slot-001")
                        .getName());

        assertEquals(
                "Renamed Breakfast",
                restored.findScheduleByPlanId("plan-001")
                        .getSlotById("slot-001")
                        .getName());
    }

    @Test
    void testActualSlotsAreDefensivelyCopied()
            throws Exception {

        JsonUserHistoryDataAccessObject dao = createDao();

        DailyFoodLog original = createLog();

        dao.saveLog(original);

        original.removeActualSlot("slot-001");

        assertNotNull(
                dao.findLogByDate(DATE)
                        .getActualSlotById("slot-001"));

        DailyFoodLog retrieved = dao.findLogByDate(DATE);

        retrieved.removeActualSlot("slot-002");

        assertNotNull(
                dao.findLogByDate(DATE)
                        .getActualSlotById("slot-002"));
    }

    // ==================== Legacy Compatibility ====================

    @Test
    void testLegacyLogRestoresNameFromPlannedSchedule()
            throws Exception {

        Files.writeString(
                historyFile(),
                legacyJson(true, ""));

        DailyFoodLog restored =
                createDao().findLogByDate(DATE);

        assertEquals(
                "Planned Breakfast",
                restored.getActualSlotById("slot-001")
                        .getName());
    }

    @Test
    void testLegacyLogFallsBackToSlotId()
            throws Exception {

        Files.writeString(
                historyFile(),
                legacyJson(false, ""));

        DailyFoodLog restored =
                createDao().findLogByDate(DATE);

        assertEquals(
                "slot-001",
                restored.getActualSlotById("slot-001")
                        .getName());
    }

    @Test
    void testSavingLegacyLogWritesActualSlotCatalog()
            throws Exception {

        Files.writeString(
                historyFile(),
                legacyJson(true, ""));

        JsonUserHistoryDataAccessObject dao = createDao();

        dao.saveLog(dao.findLogByDate(DATE));

        String savedJson = Files.readString(historyFile());

        assertTrue(savedJson.contains("\"actualSlots\""));

        DailyFoodLog restored =
                createDao().findLogByDate(DATE);

        assertEquals(
                "Planned Breakfast",
                restored.getActualSlotById("slot-001")
                        .getName());
    }

    // ==================== Invalid JSON ====================

    @Test
    void testExplicitNullActualSlotsIsRejected()
            throws IOException {

        Files.writeString(
                historyFile(),
                legacyJson(true, "\"actualSlots\":null,"));

        assertThrows(IOException.class, this::createDao);
    }

    @Test
    void testInvalidActualSlotsTypeIsRejected()
            throws IOException {

        Files.writeString(
                historyFile(),
                legacyJson(true,
                        "\"actualSlots\":\"Breakfast\","));

        assertThrows(IOException.class, this::createDao);
    }

    @Test
    void testDuplicateActualSlotIdsAreRejected()
            throws IOException {

        String slots = "\"actualSlots\":["
                + "{\"id\":\"slot-001\",\"name\":\"Breakfast\"},"
                + "{\"id\":\"slot-001\",\"name\":\"Lunch\"}"
                + "],";

        Files.writeString(
                historyFile(),
                legacyJson(false, slots));

        assertThrows(IOException.class, this::createDao);
    }

    @Test
    void testOrphanRecordedMealIsRejected()
            throws IOException {

        Files.writeString(
                historyFile(),
                legacyJson(true, "\"actualSlots\":[],"));

        assertThrows(IOException.class, this::createDao);
    }

    @Test
    void testInvalidActualSlotNameIsRejected()
            throws IOException {

        String slots = "\"actualSlots\":["
                + "{\"id\":\"slot-001\",\"name\":123}"
                + "],";

        Files.writeString(
                historyFile(),
                legacyJson(false, slots));

        assertThrows(IOException.class, this::createDao);
    }

    // ==================== Data Access Contract ====================

    @Test
    void testActualMealDataAccessInterface()
            throws Exception {

        ActualMealDataAccessInterface dao = createDao();

        dao.saveLog(createLog());

        assertNotNull(dao.findLogByDate(DATE));
    }

    @Test
    void testFailedActualSavePreservesCommittedState()
            throws Exception {

        JsonUserHistoryDataAccessObject dao = createDao();

        dao.saveLog(createLog());

        String previousJson = Files.readString(historyFile());

        Path backup = tempDir.resolve("history-backup.json");

        Files.move(historyFile(), backup);

        // Prevent atomic replacement of the destination.
        Files.createDirectory(historyFile());

        Files.writeString(
                historyFile().resolve("blocker.txt"),
                "block replacement");

        DailyFoodLog updated = dao.findLogByDate(DATE);

        updated.removeActualSlot("slot-001");

        assertThrows(
                ActualMealDataAccessException.class,
                () -> dao.saveLog(updated));

        assertNotNull(
                dao.findLogByDate(DATE)
                        .getActualSlotById("slot-001"));

        assertEquals(previousJson, Files.readString(backup));

        Files.delete(historyFile().resolve("blocker.txt"));
        Files.delete(historyFile());
        Files.move(backup, historyFile());

        assertNotNull(
                createDao().findLogByDate(DATE)
                        .getActualSlotById("slot-001"));
    }
}
