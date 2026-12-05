package data_access.persistence;

import entity.*;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class UserHistoryJsonMapperTest {

    private static final LocalDate DATE =
            LocalDate.of(2026, 12, 4);

    private FoodPortion createPortion() {
        return new FoodPortion(
                "food-001",
                "Chicken Breast",
                200.0,
                new NutritionTotals(330, 62, 0, 7.2)
        );
    }

    @Test
    void testNutritionRoundTrip() {
        NutritionTotals original =
                new NutritionTotals(330, 62, 0, 7.2);

        NutritionTotals restored =
                UserHistoryJsonMapper.toNutritionTotals(
                        UserHistoryJsonMapper.toNutritionData(original));

        assertEquals(330.0, restored.getCalories(), 0.0001);
        assertEquals(62.0, restored.getProtein(), 0.0001);
        assertEquals(0.0, restored.getCarbs(), 0.0001);
        assertEquals(7.2, restored.getFat(), 0.0001);
    }

    @Test
    void testFoodPortionRoundTrip() {
        FoodPortion restored =
                UserHistoryJsonMapper.toFoodPortion(
                        UserHistoryJsonMapper.toPortionData(
                                createPortion()));

        assertEquals("food-001", restored.getFoodId());
        assertEquals("Chicken Breast", restored.getFoodName());
        assertEquals(200.0, restored.getQuantityGrams(), 0.0001);
        assertEquals(330.0,
                restored.getNutrition().getCalories(), 0.0001);
        assertEquals(62.0,
                restored.getNutrition().getProtein(), 0.0001);
        assertEquals(0.0,
                restored.getNutrition().getCarbs(), 0.0001);
        assertEquals(7.2,
                restored.getNutrition().getFat(), 0.0001);
    }

    @Test
    void testSchedulePreservesOrderAndDuplicateNames() {
        MealSchedule original = new MealSchedule(List.of(
                new MealSlot("slot-002", "Breakfast"),
                new MealSlot("slot-001", "Breakfast"),
                new MealSlot("slot-003", "Dinner")
        ));

        MealSchedule restored =
                UserHistoryJsonMapper.toMealSchedule(
                        UserHistoryJsonMapper.toScheduleData(original));

        assertEquals(3, restored.getSlots().size());
        assertEquals("slot-002", restored.getSlots().get(0).getId());
        assertEquals("slot-001", restored.getSlots().get(1).getId());
        assertEquals("slot-003", restored.getSlots().get(2).getId());

        assertEquals("Breakfast", restored.getSlots().get(0).getName());
        assertEquals("Breakfast", restored.getSlots().get(1).getName());
    }

    @Test
    void testDailyMealPlanRoundTrip() {
        PlannedMeal meal = new PlannedMeal(
                "meal-001",
                "slot-001",
                List.of(createPortion())
        );

        DailyMealPlan original = new DailyMealPlan(
                "plan-001", DATE, List.of(meal));

        DailyMealPlan restored =
                UserHistoryJsonMapper.toDailyMealPlan(
                        DATE,
                        UserHistoryJsonMapper.toPlanData(original));

        assertEquals("plan-001", restored.getId());
        assertEquals(DATE, restored.getDate());
        assertEquals(1, restored.getPlannedMeals().size());

        PlannedMeal restoredMeal =
                restored.getPlannedMeals().get(0);

        assertEquals("meal-001", restoredMeal.getId());
        assertEquals("slot-001", restoredMeal.getMealSlotId());
        assertEquals(1, restoredMeal.getPortions().size());
        assertEquals(330.0,
                restored.getTotalNutrition().getCalories(), 0.0001);
    }

    @Test
    void testDailyFoodLogPreservesMultipleMealsInSameSlot() {
        LocalDateTime firstTime = DATE.atTime(8, 30);
        LocalDateTime secondTime = DATE.atTime(9, 15);

        RecordedMeal first = new RecordedMeal(
                "record-001",
                "slot-001",
                firstTime,
                List.of(createPortion())
        );

        RecordedMeal second = new RecordedMeal(
                "record-002",
                "slot-001",
                secondTime,
                List.of(createPortion())
        );

        DailyFoodLog original = new DailyFoodLog(
                "log-001", DATE, List.of(first, second));

        DailyFoodLog restored =
                UserHistoryJsonMapper.toDailyFoodLog(
                        DATE,
                        UserHistoryJsonMapper.toFoodLogData(original));

        assertEquals("log-001", restored.getId());
        assertEquals(DATE, restored.getDate());
        assertEquals(2, restored.getRecordedMeals().size());

        assertEquals("record-001",
                restored.getRecordedMeals().get(0).getId());
        assertEquals("record-002",
                restored.getRecordedMeals().get(1).getId());

        assertEquals("slot-001",
                restored.getRecordedMeals().get(0).getMealSlotId());
        assertEquals("slot-001",
                restored.getRecordedMeals().get(1).getMealSlotId());

        assertEquals(firstTime,
                restored.getRecordedMeals().get(0).getConsumedAt());
        assertEquals(secondTime,
                restored.getRecordedMeals().get(1).getConsumedAt());

        assertEquals(660.0,
                restored.getTotalNutrition().getCalories(), 0.0001);
    }

    @Test
    void testEmptyPlanAndScheduleRoundTrip() {
        DailyMealPlan plan = new DailyMealPlan("plan-001", DATE);
        MealSchedule schedule = new MealSchedule();

        DailyMealPlan restoredPlan =
                UserHistoryJsonMapper.toDailyMealPlan(
                        DATE,
                        UserHistoryJsonMapper.toPlanData(plan));

        MealSchedule restoredSchedule =
                UserHistoryJsonMapper.toMealSchedule(
                        UserHistoryJsonMapper.toScheduleData(schedule));

        assertEquals("plan-001", restoredPlan.getId());
        assertTrue(restoredPlan.getPlannedMeals().isEmpty());
        assertTrue(restoredSchedule.getSlots().isEmpty());
    }

    @Test
    void testMissingNutritionValueIsRejected() {
        UserHistoryJsonData.NutritionData data =
                UserHistoryJsonMapper.toNutritionData(
                        new NutritionTotals(330, 62, 0, 7.2));

        data.calories = null;

        assertThrows(IllegalArgumentException.class,
                () -> UserHistoryJsonMapper.toNutritionTotals(data));
    }

    @Test
    void testNegativeNutritionIsRejected() {
        UserHistoryJsonData.NutritionData data =
                UserHistoryJsonMapper.toNutritionData(
                        new NutritionTotals(330, 62, 0, 7.2));

        data.protein = -10.0;

        assertThrows(IllegalArgumentException.class,
                () -> UserHistoryJsonMapper.toNutritionTotals(data));
    }

    @Test
    void testInvalidQuantityIsRejected() {
        UserHistoryJsonData.PortionData data =
                UserHistoryJsonMapper.toPortionData(createPortion());

        data.quantityGrams = 0.0;

        assertThrows(IllegalArgumentException.class,
                () -> UserHistoryJsonMapper.toFoodPortion(data));
    }

    @Test
    void testDuplicateSlotIdsAreRejected() {
        MealSchedule schedule = new MealSchedule(List.of(
                new MealSlot("slot-001", "Breakfast")
        ));

        UserHistoryJsonData.ScheduleData data =
                UserHistoryJsonMapper.toScheduleData(schedule);

        data.slots.add(data.slots.get(0));

        assertThrows(IllegalArgumentException.class,
                () -> UserHistoryJsonMapper.toMealSchedule(data));
    }

    @Test
    void testRecordedMealWithIncorrectDateIsRejected() {
        RecordedMeal meal = new RecordedMeal(
                "record-001",
                "slot-001",
                DATE.atTime(8, 30),
                List.of(createPortion())
        );

        DailyFoodLog original = new DailyFoodLog(
                "log-001", DATE, List.of(meal));

        UserHistoryJsonData.FoodLogData data =
                UserHistoryJsonMapper.toFoodLogData(original);

        assertThrows(IllegalArgumentException.class,
                () -> UserHistoryJsonMapper.toDailyFoodLog(
                        DATE.plusDays(1), data));
    }

    @Test
    void testRestoredPlanIsIndependentOfOriginal() {
        PlannedMeal meal = new PlannedMeal(
                "meal-001",
                "slot-001",
                List.of(createPortion())
        );

        DailyMealPlan original = new DailyMealPlan(
                "plan-001", DATE, List.of(meal));

        DailyMealPlan restored =
                UserHistoryJsonMapper.toDailyMealPlan(
                        DATE,
                        UserHistoryJsonMapper.toPlanData(original));

        restored.getPlannedMeals().get(0).removePortion(0);

        assertEquals(1,
                original.getPlannedMeals().get(0).getPortions().size());

        assertTrue(
                restored.getPlannedMeals().get(0).getPortions().isEmpty());
    }
}
