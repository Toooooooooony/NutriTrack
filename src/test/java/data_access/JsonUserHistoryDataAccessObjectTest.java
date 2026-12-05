package data_access;

import entity.DailyFoodLog;
import entity.DailyMealPlan;
import entity.FoodItem;
import entity.FoodPortion;
import entity.MealSchedule;
import entity.MealSlot;
import entity.NutritionTotals;
import entity.PlannedMeal;
import entity.RecordedMeal;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import use_case.create_plan.CreatePlanDataAccessException;
import use_case.edit_meal.PlannedMealDataAccessException;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class JsonUserHistoryDataAccessObjectTest {

    private static final LocalDate DATE =
            LocalDate.of(2026, 11, 27);

    @TempDir
    Path tempDir;

    private Path historyFile;
    private InMemoryFoodDataAccessObject foodBank;
    private JsonUserHistoryDataAccessObject dao;

    @BeforeEach
    void setUp() throws IOException {

        historyFile = tempDir.resolve("user_history.json");

        foodBank = new InMemoryFoodDataAccessObject();

        dao = new JsonUserHistoryDataAccessObject(
                historyFile, foodBank);
    }

    private FoodPortion createPortion() {

        return new FoodPortion(
                "food-001",
                "Chicken Breast",
                200,
                new NutritionTotals(330, 62, 0, 7.2));
    }

    private MealSchedule createSchedule() {

        return new MealSchedule(List.of(
                new MealSlot("slot-001", "Breakfast"),
                new MealSlot("slot-002", "Lunch"),
                new MealSlot("slot-003", "Dinner")));
    }

    private DailyMealPlan createPlan(LocalDate date) {

        PlannedMeal meal = new PlannedMeal(
                "meal-" + date,
                "slot-001",
                List.of(createPortion()));

        return new DailyMealPlan(
                "plan-" + date,
                date,
                List.of(meal));
    }

    private DailyFoodLog createLog(LocalDate date) {

        RecordedMeal meal = new RecordedMeal(
                "recorded-" + date,
                "slot-001",
                date.atTime(9, 30),
                List.of(createPortion()));

        return new DailyFoodLog(
                "log-" + date,
                date,
                List.of(meal));
    }

    private JsonUserHistoryDataAccessObject reload()
            throws IOException {

        return new JsonUserHistoryDataAccessObject(
                historyFile, foodBank);
    }

    @Test
    void testMissingFileStartsWithEmptyHistory() {

        assertFalse(dao.existsByDate(DATE));
        assertNull(dao.findPlanByDate(DATE));
        assertNull(dao.findLogByDate(DATE));
        assertNull(dao.findScheduleByPlanId("unknown"));
        assertFalse(Files.exists(historyFile));
    }

    @Test
    void testSavePlanAndSchedule() throws Exception {

        DailyMealPlan plan = createPlan(DATE);

        dao.save(plan, createSchedule());

        assertTrue(dao.existsByDate(DATE));
        assertTrue(Files.exists(historyFile));

        assertEquals(plan.getId(),
                dao.findPlanByDate(DATE).getId());

        assertEquals(3,
                dao.findScheduleByPlanId(plan.getId())
                        .getSlots().size());
    }

    @Test
    void testPlanSurvivesRepositoryRestart()
            throws Exception {

        dao.save(createPlan(DATE), createSchedule());

        JsonUserHistoryDataAccessObject restored = reload();

        DailyMealPlan plan = restored.findPlanByDate(DATE);

        assertNotNull(plan);
        assertEquals(DATE, plan.getDate());
        assertEquals(1, plan.getPlannedMeals().size());

        assertEquals(330,
                plan.getTotalNutrition().getCalories(),
                0.001);
    }

    @Test
    void testScheduleSurvivesRepositoryRestart()
            throws Exception {

        DailyMealPlan plan = createPlan(DATE);

        dao.save(plan, createSchedule());

        MealSchedule restored = reload()
                .findScheduleByPlanId(plan.getId());

        assertNotNull(restored);
        assertEquals(3, restored.getSlots().size());

        assertEquals("Breakfast",
                restored.getSlots().get(0).getName());

        assertEquals("Lunch",
                restored.getSlots().get(1).getName());

        assertEquals("Dinner",
                restored.getSlots().get(2).getName());
    }

    @Test
    void testUpdatePlanPersistsChanges()
            throws Exception {

        dao.save(createPlan(DATE), createSchedule());

        DailyMealPlan updated = dao.findPlanByDate(DATE);

        updated.getPlannedMeals().get(0)
                .addPortion(createPortion());

        dao.saveUpdatedPlan(updated);

        DailyMealPlan restored = reload()
                .findPlanByDate(DATE);

        assertEquals(2,
                restored.getPlannedMeals().get(0)
                        .getPortions().size());

        assertEquals(660,
                restored.getTotalNutrition().getCalories(),
                0.001);
    }

    @Test
    void testUpdatePlanAndSchedulePersistsBoth()
            throws Exception {

        DailyMealPlan plan = createPlan(DATE);

        dao.save(plan, createSchedule());

        MealSchedule schedule = createSchedule();

        schedule.addSlot(
                new MealSlot("slot-004", "Snack"));

        plan.addMeal(new PlannedMeal(
                "snack-meal",
                "slot-004",
                List.of(createPortion())));

        dao.saveUpdatedPlanAndSchedule(plan, schedule);

        JsonUserHistoryDataAccessObject restored = reload();

        assertEquals(4,
                restored.findScheduleByPlanId(plan.getId())
                        .getSlots().size());

        assertEquals(2,
                restored.findPlanByDate(DATE)
                        .getPlannedMeals().size());
    }

    @Test
    void testSaveActualLogWithoutPlan()
            throws Exception {

        dao.saveLog(createLog(DATE));

        assertNull(dao.findPlanByDate(DATE));
        assertFalse(dao.existsByDate(DATE));

        DailyFoodLog log = reload().findLogByDate(DATE);

        assertNotNull(log);
        assertEquals(1, log.getRecordedMeals().size());

        assertEquals(330,
                log.getTotalNutrition().getCalories(),
                0.001);
    }

    @Test
    void testPlanAndActualLogCoexist()
            throws Exception {

        dao.save(createPlan(DATE), createSchedule());
        dao.saveLog(createLog(DATE));

        JsonUserHistoryDataAccessObject restored = reload();

        assertNotNull(restored.findPlanByDate(DATE));
        assertNotNull(restored.findLogByDate(DATE));

        assertEquals(330,
                restored.findPlanByDate(DATE)
                        .getTotalNutrition().getCalories(),
                0.001);

        assertEquals(330,
                restored.findLogByDate(DATE)
                        .getTotalNutrition().getCalories(),
                0.001);
    }

    @Test
    void testReplacingActualLogPreservesPlan()
            throws Exception {

        dao.save(createPlan(DATE), createSchedule());
        dao.saveLog(createLog(DATE));

        DailyFoodLog emptyLog = new DailyFoodLog(
                "log-" + DATE, DATE);

        dao.saveLog(emptyLog);

        JsonUserHistoryDataAccessObject restored = reload();

        assertNotNull(restored.findPlanByDate(DATE));

        assertTrue(restored.findLogByDate(DATE)
                .getRecordedMeals().isEmpty());
    }

    @Test
    void testMultipleHistoricalDates()
            throws Exception {

        for (int index = 0; index < 7; index++) {

            LocalDate date = DATE.plusDays(index);

            dao.save(createPlan(date), createSchedule());
            dao.saveLog(createLog(date));
        }

        JsonUserHistoryDataAccessObject restored = reload();

        for (int index = 0; index < 7; index++) {

            LocalDate date = DATE.plusDays(index);

            assertNotNull(restored.findPlanByDate(date));
            assertNotNull(restored.findLogByDate(date));
        }

        assertNull(restored.findPlanByDate(
                DATE.minusDays(1)));
    }

    @Test
    void testDuplicatePlanIsRejected()
            throws Exception {

        dao.save(createPlan(DATE), createSchedule());

        String original = Files.readString(historyFile);

        assertThrows(CreatePlanDataAccessException.class,
                () -> dao.save(
                        createPlan(DATE), createSchedule()));

        assertEquals(original,
                Files.readString(historyFile));
    }

    @Test
    void testUnknownPlanUpdateIsRejected() {

        assertThrows(PlannedMealDataAccessException.class,
                () -> dao.saveUpdatedPlan(createPlan(DATE)));

        assertFalse(Files.exists(historyFile));
    }

    @Test
    void testPlanWithMissingSlotIsRejected()
            throws Exception {

        dao.save(createPlan(DATE), createSchedule());

        String original = Files.readString(historyFile);

        MealSchedule invalidSchedule = new MealSchedule();

        assertThrows(PlannedMealDataAccessException.class,
                () -> dao.saveUpdatedPlanAndSchedule(
                        createPlan(DATE), invalidSchedule));

        assertEquals(original,
                Files.readString(historyFile));
    }

    @Test
    void testSavedPlanIsDefensivelyCopied()
            throws Exception {

        DailyMealPlan original = createPlan(DATE);

        dao.save(original, createSchedule());

        original.getPlannedMeals().get(0)
                .addPortion(createPortion());

        assertEquals(1,
                dao.findPlanByDate(DATE)
                        .getPlannedMeals().get(0)
                        .getPortions().size());
    }

    @Test
    void testRetrievedPlanIsDefensivelyCopied()
            throws Exception {

        dao.save(createPlan(DATE), createSchedule());

        DailyMealPlan retrieved = dao.findPlanByDate(DATE);

        retrieved.getPlannedMeals().get(0)
                .addPortion(createPortion());

        assertEquals(1,
                dao.findPlanByDate(DATE)
                        .getPlannedMeals().get(0)
                        .getPortions().size());
    }

    @Test
    void testRetrievedLogIsDefensivelyCopied()
            throws Exception {

        dao.saveLog(createLog(DATE));

        DailyFoodLog retrieved = dao.findLogByDate(DATE);

        retrieved.getRecordedMeals().get(0)
                .addPortion(createPortion());

        assertEquals(1,
                dao.findLogByDate(DATE)
                        .getRecordedMeals().get(0)
                        .getPortions().size());
    }

    @Test
    void testFoodBankLookupDelegation()
            throws Exception {

        FoodItem food = new FoodItem(
                "food-001",
                "Chicken Breast",
                new NutritionTotals(165, 31, 0, 3.6));

        foodBank.addFood(food);

        assertEquals(1, dao.findAllFoods().size());

        assertEquals("Chicken Breast",
                dao.findFoodById("food-001").getName());

        assertNull(dao.findFoodById("unknown"));
    }

    @Test
    void testDeletingFoodPreservesHistoricalSnapshots()
            throws Exception {

        foodBank.addFood(new FoodItem(
                "food-001",
                "Chicken Breast",
                new NutritionTotals(165, 31, 0, 3.6)));

        dao.save(createPlan(DATE), createSchedule());
        dao.saveLog(createLog(DATE));

        foodBank.deleteFood("food-001");

        JsonUserHistoryDataAccessObject restored = reload();

        assertNull(restored.findFoodById("food-001"));

        assertEquals(330,
                restored.findPlanByDate(DATE)
                        .getTotalNutrition().getCalories(),
                0.001);

        assertEquals(330,
                restored.findLogByDate(DATE)
                        .getTotalNutrition().getCalories(),
                0.001);
    }

    @Test
    void testFailedSaveDoesNotPublishCandidateState()
            throws Exception {

        dao.save(createPlan(DATE), createSchedule());

        Path backup = tempDir.resolve("history_backup.json");

        Files.move(historyFile, backup);
        Files.createDirectory(historyFile);
        Files.writeString(
                historyFile.resolve("blocked.txt"),
                "Prevent replacement");

        DailyMealPlan updated = dao.findPlanByDate(DATE);

        updated.getPlannedMeals().get(0)
                .addPortion(createPortion());

        assertThrows(PlannedMealDataAccessException.class,
                () -> dao.saveUpdatedPlan(updated));

        assertEquals(330,
                dao.findPlanByDate(DATE)
                        .getTotalNutrition().getCalories(),
                0.001);

        Files.delete(historyFile.resolve("blocked.txt"));
        Files.delete(historyFile);
        Files.move(backup, historyFile);

        assertEquals(330,
                reload().findPlanByDate(DATE)
                        .getTotalNutrition().getCalories(),
                0.001);
    }

    @Test
    void testMalformedJsonIsNotOverwritten()
            throws IOException {

        String malformed = "{ invalid json";

        Files.writeString(historyFile, malformed);

        assertThrows(IOException.class,
                this::reload);

        assertEquals(malformed,
                Files.readString(historyFile));
    }
}
