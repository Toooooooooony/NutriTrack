package data_access.persistence;

import entity.*;
import data_access.persistence.UserHistoryJsonData.*;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Set;

/**
 * Converts domain entities to and from JSON-compatible
 * persistence data while preserving entity validation.
 */
public final class UserHistoryJsonMapper {

    private UserHistoryJsonMapper() {
    }

    // ==================== Nutrition ====================

    public static NutritionData toNutritionData(
            NutritionTotals nutrition) {

        NutritionData data = new NutritionData();

        data.calories = nutrition.getCalories();
        data.protein = nutrition.getProtein();
        data.carbs = nutrition.getCarbs();
        data.fat = nutrition.getFat();

        return data;
    }

    public static NutritionTotals toNutritionTotals(
            NutritionData data) {

        require(data, "Nutrition data");

        return new NutritionTotals(
                require(data.calories, "Calories"),
                require(data.protein, "Protein"),
                require(data.carbs, "Carbs"),
                require(data.fat, "Fat")
        );
    }

    // ==================== Food Portion ====================

    public static PortionData toPortionData(
            FoodPortion portion) {

        PortionData data = new PortionData();

        data.foodId = portion.getFoodId();
        data.foodName = portion.getFoodName();
        data.quantityGrams = portion.getQuantityGrams();
        data.nutrition = toNutritionData(
                portion.getNutrition());

        return data;
    }

    public static FoodPortion toFoodPortion(
            PortionData data) {

        require(data, "Food portion data");

        return new FoodPortion(
                data.foodId,
                data.foodName,
                require(data.quantityGrams, "Food quantity"),
                toNutritionTotals(data.nutrition)
        );
    }

    // ==================== Portion Lists ====================

    private static List<PortionData> toPortionDataList(
            List<FoodPortion> portions) {

        List<PortionData> result = new ArrayList<>();

        for (FoodPortion portion : portions) {
            result.add(toPortionData(portion));
        }

        return result;
    }

    private static List<FoodPortion> toFoodPortionList(
            List<PortionData> portions) {

        require(portions, "Food portion list");

        List<FoodPortion> result = new ArrayList<>();

        for (PortionData portion : portions) {
            result.add(toFoodPortion(portion));
        }

        return result;
    }

    // ==================== Meal Slot ====================

    public static SlotData toSlotData(MealSlot slot) {

        SlotData data = new SlotData();

        data.id = slot.getId();
        data.name = slot.getName();

        return data;
    }

    public static MealSlot toMealSlot(SlotData data) {

        require(data, "Meal slot data");

        return new MealSlot(data.id, data.name);
    }

    // ==================== Meal Schedule ====================

    public static ScheduleData toScheduleData(
            MealSchedule schedule) {

        ScheduleData data = new ScheduleData();

        data.slots = new ArrayList<>();

        for (MealSlot slot : schedule.getSlots()) {
            data.slots.add(toSlotData(slot));
        }

        return data;
    }

    public static MealSchedule toMealSchedule(
            ScheduleData data) {

        require(data, "Meal schedule data");
        require(data.slots, "Meal slot list");

        List<MealSlot> slots = new ArrayList<>();

        for (SlotData slot : data.slots) {
            slots.add(toMealSlot(slot));
        }

        return new MealSchedule(slots);
    }

    // ==================== Planned Meal ====================

    public static PlannedMealData toPlannedMealData(
            PlannedMeal meal) {

        PlannedMealData data = new PlannedMealData();

        data.id = meal.getId();
        data.mealSlotId = meal.getMealSlotId();
        data.portions = toPortionDataList(
                meal.getPortions());

        return data;
    }

    public static PlannedMeal toPlannedMeal(
            PlannedMealData data) {

        require(data, "Planned meal data");

        return new PlannedMeal(
                data.id,
                data.mealSlotId,
                toFoodPortionList(data.portions)
        );
    }

    // ==================== Recorded Meal ====================

    public static RecordedMealData toRecordedMealData(
            RecordedMeal meal) {

        RecordedMealData data = new RecordedMealData();

        data.id = meal.getId();
        data.mealSlotId = meal.getMealSlotId();
        data.consumedAt = meal.getConsumedAt().toString();
        data.portions = toPortionDataList(
                meal.getPortions());

        return data;
    }

    public static RecordedMeal toRecordedMeal(
            RecordedMealData data) {

        require(data, "Recorded meal data");

        return new RecordedMeal(
                data.id,
                data.mealSlotId,
                LocalDateTime.parse(
                        require(data.consumedAt,
                                "Consumption timestamp")),
                toFoodPortionList(data.portions)
        );
    }

    // ==================== Daily Meal Plan ====================

    public static PlanData toPlanData(
            DailyMealPlan plan) {

        PlanData data = new PlanData();

        data.id = plan.getId();
        data.plannedMeals = new ArrayList<>();

        for (PlannedMeal meal : plan.getPlannedMeals()) {
            data.plannedMeals.add(
                    toPlannedMealData(meal));
        }

        return data;
    }

    public static DailyMealPlan toDailyMealPlan(
            LocalDate date,
            PlanData data) {

        require(data, "Daily meal plan data");
        require(data.plannedMeals, "Planned meal list");

        List<PlannedMeal> meals = new ArrayList<>();

        for (PlannedMealData meal : data.plannedMeals) {
            meals.add(toPlannedMeal(meal));
        }

        return new DailyMealPlan(
                data.id, date, meals);
    }

    // ==================== Daily Food Log ====================

    public static FoodLogData toFoodLogData(
            DailyFoodLog log) {

        FoodLogData data = new FoodLogData();

        data.id = log.getId();
        data.actualSlots = new ArrayList<>();
        data.recordedMeals = new ArrayList<>();

        for (MealSlot slot : log.getActualSlots()) {
            data.actualSlots.add(toSlotData(slot));
        }

        for (RecordedMeal meal : log.getRecordedMeals()) {
            data.recordedMeals.add(
                    toRecordedMealData(meal));
        }

        return data;
    }

    public static DailyFoodLog toDailyFoodLog(
            LocalDate date,
            FoodLogData data) {

        return toDailyFoodLog(date, data, null);
    }

    /**
     * Restores a food log, including legacy logs without an
     * explicit actual slot catalog.
     *
     * @param date date of the food log
     * @param data persisted food log data
     * @param plannedSchedule optional schedule for legacy slot names
     * @return restored daily food log
     */
    public static DailyFoodLog toDailyFoodLog(
            LocalDate date,
            FoodLogData data,
            MealSchedule plannedSchedule) {

        require(data, "Daily food log data");
        require(data.recordedMeals, "Recorded meal list");

        List<RecordedMeal> meals = new ArrayList<>();
        List<MealSlot> slots = new ArrayList<>();

        for (RecordedMealData meal : data.recordedMeals) {
            meals.add(toRecordedMeal(meal));
        }

        if (data.actualSlots != null) {

            for (SlotData slot : data.actualSlots) {
                slots.add(toMealSlot(slot));
            }

        } else {

            Set<String> existingSlotIds = new HashSet<>();

            for (RecordedMeal meal : meals) {

                String slotId = meal.getMealSlotId();

                if (existingSlotIds.add(slotId)) {

                    MealSlot plannedSlot =
                            plannedSchedule == null
                                    ? null
                                    : plannedSchedule.getSlotById(slotId);

                    String slotName = plannedSlot == null
                            ? slotId
                            : plannedSlot.getName();

                    slots.add(new MealSlot(slotId, slotName));
                }
            }
        }

        return new DailyFoodLog(
                data.id, date, slots, meals);
    }

    // ==================== Validation ====================

    private static <T> T require(
            T value, String fieldName) {

        if (value == null) {
            throw new IllegalArgumentException(
                    fieldName + " is required.");
        }

        return value;
    }
}
