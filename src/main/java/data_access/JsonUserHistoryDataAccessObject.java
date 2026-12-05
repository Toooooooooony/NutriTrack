package data_access;

import data_access.persistence.UserHistoryJsonStorage;
import data_access.persistence.UserHistoryState;
import entity.DailyFoodLog;
import entity.DailyMealPlan;
import entity.FoodItem;
import entity.MealSchedule;
import use_case.create_plan.CreatePlanDataAccessException;
import use_case.create_plan.CreatePlanDataAccessInterface;
import use_case.daily_summary.DailySummaryDataAccessInterface;
import use_case.edit_meal.PlannedMealDataAccessException;
import use_case.edit_meal.PlannedMealDataAccessInterface;
import use_case.edit_meal.slot.MealSlotDataAccessInterface;
import use_case.food_bank.FoodBankLookup;
import use_case.actual_meal.ActualMealDataAccessException;
import use_case.actual_meal.ActualMealDataAccessInterface;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * JSON-backed repository for daily meal plans, meal schedules,
 * and actual food logs.
 *
 * Repository changes are persisted before the updated
 * in-memory state becomes visible to other use cases.
 */
public final class JsonUserHistoryDataAccessObject
        implements CreatePlanDataAccessInterface,
        PlannedMealDataAccessInterface,
        MealSlotDataAccessInterface,
        DailySummaryDataAccessInterface,
        ActualMealDataAccessInterface {

    private final UserHistoryJsonStorage storage;
    private final FoodBankLookup foodBankLookup;

    private UserHistoryState state;

    /**
     * Loads an existing user history repository or initializes
     * an empty repository when the JSON file does not exist.
     *
     * @param filePath location of the user history JSON file
     * @param foodBankLookup read-only access to the Food Bank
     * @throws IOException if existing history cannot be loaded
     */
    public JsonUserHistoryDataAccessObject(
            Path filePath,
            FoodBankLookup foodBankLookup)
            throws IOException {

        this.storage = new UserHistoryJsonStorage(filePath);

        this.foodBankLookup = Objects.requireNonNull(
                foodBankLookup,
                "Food Bank lookup is required.");

        try {
            this.state = UserHistoryState.fromJsonData(
                    storage.load());

        } catch (RuntimeException exception) {
            throw new IOException(
                    "Invalid user history data in " + filePath,
                    exception);
        }
    }

    // ==================== Read Operations ====================

    @Override
    public synchronized boolean existsByDate(LocalDate date) {
        return state.existsByDate(date);
    }

    @Override
    public synchronized DailyMealPlan findPlanByDate(
            LocalDate date) {

        return state.findPlanByDate(date);
    }

    @Override
    public synchronized MealSchedule findScheduleByPlanId(
            String planId) {

        return state.findScheduleByPlanId(planId);
    }

    @Override
    public synchronized DailyFoodLog findLogByDate(
            LocalDate date) {

        return state.findLogByDate(date);
    }

    // ==================== Food Bank Lookup ====================

    @Override
    public List<FoodItem> findAllFoods()
            throws PlannedMealDataAccessException {

        try {
            return new ArrayList<>(
                    foodBankLookup.getAllFoods());

        } catch (RuntimeException exception) {
            throw new PlannedMealDataAccessException(
                    "Unable to retrieve foods from the Food Bank.",
                    exception);
        }
    }

    @Override
    public FoodItem findFoodById(String foodId)
            throws PlannedMealDataAccessException {

        try {
            return foodBankLookup.getFoodById(foodId);

        } catch (RuntimeException exception) {
            throw new PlannedMealDataAccessException(
                    "Unable to retrieve the selected food.",
                    exception);
        }
    }

    // ==================== Plan Creation ====================

    @Override
    public synchronized void save(
            DailyMealPlan plan,
            MealSchedule schedule)
            throws CreatePlanDataAccessException {

        try {
            UserHistoryState candidate = state.copy();

            candidate.createPlan(plan, schedule);

            commit(candidate);

        } catch (IOException | RuntimeException exception) {
            throw new CreatePlanDataAccessException(
                    "Unable to save the daily meal plan: "
                            + exception.getMessage(),
                    exception);
        }
    }

    // ==================== Plan Editing ====================

    @Override
    public synchronized void saveUpdatedPlan(
            DailyMealPlan plan)
            throws PlannedMealDataAccessException {

        try {
            UserHistoryState candidate = state.copy();

            candidate.updatePlan(plan);

            commit(candidate);

        } catch (IOException | RuntimeException exception) {
            throw new PlannedMealDataAccessException(
                    "Unable to update the daily meal plan: "
                            + exception.getMessage(),
                    exception);
        }
    }

    @Override
    public synchronized void saveUpdatedPlanAndSchedule(
            DailyMealPlan plan,
            MealSchedule schedule)
            throws PlannedMealDataAccessException {

        try {
            UserHistoryState candidate = state.copy();

            candidate.updatePlanAndSchedule(plan, schedule);

            commit(candidate);

        } catch (IOException | RuntimeException exception) {
            throw new PlannedMealDataAccessException(
                    "Unable to update the plan and schedule: "
                            + exception.getMessage(),
                    exception);
        }
    }

    // ==================== Actual Food Persistence ====================

    /**
     * Creates or replaces the actual food log for its date.
     *
     * Planned meal data remains unchanged.
     *
     * @param log complete daily food log
     * @throws ActualMealDataAccessException if persistence fails
     */
    @Override
    public synchronized void saveLog(DailyFoodLog log)
            throws ActualMealDataAccessException {

        try {
            UserHistoryState candidate = state.copy();

            candidate.putFoodLog(log);

            commit(candidate);

        } catch (IOException | RuntimeException exception) {
            throw new ActualMealDataAccessException(
                    "Unable to save the daily food log: "
                            + exception.getMessage(),
                    exception);
        }
    }

    // ==================== Atomic Persistence ====================

    /**
     * Persists a candidate repository state before replacing
     * the currently committed in-memory state.
     *
     * @param candidate proposed repository state
     * @throws IOException if persistence fails
     */
    private void commit(UserHistoryState candidate)
            throws IOException {

        storage.save(candidate.toJsonData());

        state = candidate;
    }
}