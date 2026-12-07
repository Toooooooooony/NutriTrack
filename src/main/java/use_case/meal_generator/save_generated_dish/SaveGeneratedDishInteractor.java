package use_case.meal_generator.save_generated_dish;

import entity.DailyMealPlan;
import entity.FoodPortion;
import entity.MealSchedule;
import entity.PlannedMeal;
import use_case.meal_generator.save_generated_dish.SaveGeneratedDishDataAccessInterface.PersistenceException;
import use_case.meal_generator.save_generated_dish.SaveGeneratedDishInputData.DishSnapshot;
import use_case.meal_generator.save_generated_dish.SaveGeneratedDishOutputData.MealSlotChoices;
import use_case.meal_generator.save_generated_dish.SaveGeneratedDishOutputData.MealSlotOption;
import use_case.meal_generator.save_generated_dish.SaveGeneratedDishOutputData.SaveResult;

import java.time.Clock;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

/** Adds a generated nutrition snapshot to an existing meal plan. */
public final class SaveGeneratedDishInteractor implements SaveGeneratedDishInputBoundary {
    private static final String PAST_DATE_MESSAGE = "Past meal plans are read-only. Select today or a future date.";

    private final SaveGeneratedDishDataAccessInterface mealPlanDataAccess;
    private final SaveGeneratedDishOutputBoundary outputBoundary;
    private final Clock clock;

    public SaveGeneratedDishInteractor(SaveGeneratedDishDataAccessInterface mealPlanDataAccess,
                                       SaveGeneratedDishOutputBoundary outputBoundary) {
        this(mealPlanDataAccess, outputBoundary, Clock.systemDefaultZone());
    }

    public SaveGeneratedDishInteractor(SaveGeneratedDishDataAccessInterface mealPlanDataAccess,
                                       SaveGeneratedDishOutputBoundary outputBoundary, Clock clock) {
        this.mealPlanDataAccess = mealPlanDataAccess;
        this.outputBoundary = outputBoundary;
        this.clock = clock;
    }

    @Override
    public void loadMealSlots(LocalDate date) {
        if (date == null) {
            outputBoundary.prepareMealSlotChoices(
                    new MealSlotChoices(null, List.of(), "Enter a date in YYYY-MM-DD format."));
            return;
        }

        if (date.isBefore(LocalDate.now(clock))) {
            outputBoundary.prepareMealSlotChoices(new MealSlotChoices(date, List.of(), PAST_DATE_MESSAGE));
            return;
        }

        try {
            DailyMealPlan plan = mealPlanDataAccess.findPlanByDate(date);
            if (plan == null) {
                outputBoundary.prepareMealSlotChoices(
                        new MealSlotChoices(date, List.of(), "No meal plan exists for this date."));
                return;
            }

            MealSchedule schedule = mealPlanDataAccess.findScheduleByPlanId(plan.getId());
            List<MealSlotOption> options = schedule == null
                    ? List.of()
                    : schedule.getSlots().stream()
                    .map(slot -> new MealSlotOption(slot.getId(), slot.getName()))
                    .collect(Collectors.toList());

            String message = options.isEmpty() ? "No meal slots are available for this date." : "";
            outputBoundary.prepareMealSlotChoices(new MealSlotChoices(date, options, message));
        } catch (PersistenceException exception) {
            outputBoundary.prepareMealSlotChoices(
                    new MealSlotChoices(date, List.of(), "Could not load meal slots."));
        }
    }

    @Override
    public void execute(SaveGeneratedDishInputData input) {
        if (input == null || input.date == null) {
            outputBoundary.prepareSaveResult(new SaveResult(false, "Select a date."));
            return;
        }
        if (input.date.isBefore(LocalDate.now(clock))) {
            outputBoundary.prepareSaveResult(new SaveResult(false, PAST_DATE_MESSAGE));
            return;
        }
        if (input.mealSlotId == null || input.mealSlotId.isBlank()) {
            outputBoundary.prepareSaveResult(new SaveResult(false, "Select a meal slot."));
            return;
        }

        DishSnapshot dish = input.dish;
        if (dish == null || dish.title == null || dish.title.isBlank()) {
            outputBoundary.prepareSaveResult(new SaveResult(false, "The dish title is missing."));
            return;
        }
        // NutritionTotals validates finite, nonnegative nutrients when it is constructed.
        if (!Double.isFinite(dish.grams) || dish.grams < 0 || (dish.grams == 0 && !dish.partialWeight)
                || dish.nutrition == null) {
            outputBoundary.prepareSaveResult(new SaveResult(false, "Dish nutrition or weight is incomplete."));
            return;
        }

        if ((dish.targetNotApplied || dish.partialWeight || !dish.nutrition.isComplete())
                && !input.incompleteConfirmed) {
            outputBoundary.prepareSaveResult(new SaveResult(false, "Confirm the incomplete dish before saving."));
            return;
        }

        try {
            DailyMealPlan plan = mealPlanDataAccess.findPlanByDate(input.date);
            if (plan == null) {
                outputBoundary.prepareSaveResult(new SaveResult(false, "No meal plan exists for this date."));
                return;
            }

            MealSchedule schedule = mealPlanDataAccess.findScheduleByPlanId(plan.getId());
            if (schedule == null || schedule.getSlotById(input.mealSlotId) == null) {
                outputBoundary.prepareSaveResult(new SaveResult(false, "The selected meal slot no longer exists."));
                return;
            }

            DailyMealPlan updatedPlan = copyPlan(plan);
            PlannedMeal meal = updatedPlan.getMealBySlotId(input.mealSlotId);
            if (meal == null) {
                meal = new PlannedMeal(UUID.randomUUID().toString(), input.mealSlotId);
                updatedPlan.addMeal(meal);
            }

            // The dish- prefix reserves a distinct ID namespace for generated dishes.
            // These portions carry their own nutrition and need no Food Bank entry.
            meal.addPortion(new FoodPortion(
                    "dish-" + UUID.randomUUID(), dish.title, dish.grams, dish.nutrition, dish.partialWeight));
            try {
                updatedPlan.getTotalNutrition();
            } catch (IllegalArgumentException exception) {
                outputBoundary.prepareSaveResult(new SaveResult(false, "The dish exceeds the plan's nutrition range."));
                return;
            }
            mealPlanDataAccess.saveUpdatedPlan(updatedPlan);
            outputBoundary.prepareSaveResult(new SaveResult(true, "Dish added to meal plan."));
        } catch (PersistenceException exception) {
            outputBoundary.prepareSaveResult(new SaveResult(false, "Could not save the dish."));
        }
    }

    private static DailyMealPlan copyPlan(DailyMealPlan plan) {
        List<PlannedMeal> meals = new ArrayList<>();
        for (PlannedMeal meal : plan.getPlannedMeals()) {
            meals.add(new PlannedMeal(meal.getId(), meal.getMealSlotId(), meal.getPortions()));
        }
        return new DailyMealPlan(plan.getId(), plan.getDate(), meals);
    }
}
