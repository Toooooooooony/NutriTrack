package data_access.persistence;

import java.util.List;

/**
 * Defines the JSON-compatible data structure used to persist
 * the user's planned meals and actual food history.
 */
public final class UserHistoryJsonData {

    public Integer schemaVersion;
    public List<DayData> days;

    public static final class DayData {
        public String date;
        public ScheduleData schedule;
        public PlanData plan;
        public FoodLogData foodLog;
    }

    public static final class ScheduleData {
        public List<SlotData> slots;
    }

    public static final class SlotData {
        public String id;
        public String name;
    }

    public static final class PlanData {
        public String id;
        public List<PlannedMealData> plannedMeals;
    }

    public static final class FoodLogData {
        public String id;
        public List<SlotData> actualSlots;
        public List<RecordedMealData> recordedMeals;
    }

    public static final class PlannedMealData {
        public String id;
        public String mealSlotId;
        public List<PortionData> portions;
    }

    public static final class RecordedMealData {
        public String id;
        public String mealSlotId;
        public String consumedAt;
        public List<PortionData> portions;
    }

    public static final class PortionData {
        public String foodId;
        public String foodName;
        public Double quantityGrams;
        public NutritionData nutrition;
    }

    public static final class NutritionData {
        public Double calories;
        public Double protein;
        public Double carbs;
        public Double fat;
    }
}
