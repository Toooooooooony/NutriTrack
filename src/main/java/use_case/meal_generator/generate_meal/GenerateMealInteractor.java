package use_case.meal_generator.generate_meal;

import entity.FoodItem;
import entity.NutritionTotals;
import use_case.food_bank.FoodBankLookup;
import use_case.meal_generator.generate_meal.GenerateMealOutputBoundary.RecipeFailureReason;
import use_case.meal_generator.generate_meal.GenerateMealOutputData.Option;
import use_case.meal_generator.search_recipe.SearchRecipeInputBoundary;
import use_case.meal_generator.search_recipe.SearchRecipeInputData;
import use_case.meal_generator.search_recipe.SearchRecipeOutputBoundary;
import use_case.meal_generator.search_recipe.SearchRecipeOutputData;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

import entity.DailyMealPlan;
import entity.MealSchedule;
import use_case.edit_meal.PlannedMealDataAccessException;
import use_case.edit_meal.PlannedMealDataAccessInterface;
import use_case.meal_generator.generate_meal.GenerateMealOutputData.MealSlotChoices;
import use_case.meal_generator.generate_meal.GenerateMealOutputData.MealSlotOption;
import java.time.LocalDate;

import entity.FoodPortion;
import entity.PlannedMeal;
import use_case.meal_generator.generate_meal.GenerateMealInputData.DishSnapshot;
import use_case.meal_generator.generate_meal.GenerateMealInputData.SaveDish;
import use_case.meal_generator.generate_meal.GenerateMealOutputData.SaveResult;
import java.util.UUID;

/** Loads ingredient choices, validates generation requests, and delegates recipe search. */
public final class GenerateMealInteractor implements GenerateMealInputBoundary {
    private final FoodBankLookup foodBank;
    private final PlannedMealDataAccessInterface mealPlanDataAccess;
    private final GenerateMealOutputBoundary outputBoundary;
    private final SearchRecipeInputBoundary recipeSearch;

    public GenerateMealInteractor(FoodBankLookup foodBank,
                                  PlannedMealDataAccessInterface mealPlanDataAccess,
                                  GenerateMealOutputBoundary outputBoundary,
                                  SearchRecipeInputBoundary recipeSearch) {
        this.foodBank = foodBank;
        this.mealPlanDataAccess = mealPlanDataAccess;
        this.outputBoundary = outputBoundary;
        this.recipeSearch = recipeSearch;
    }

    @Override
    public void loadIngredients() {
        List<Option> choices = foodBank.getAllFoods().stream()
                .sorted(Comparator.comparing(FoodItem::getName, String.CASE_INSENSITIVE_ORDER))
                .map(food -> new Option(food.getId(), food.getName(),
                        food.getNutritionPer100g().getCalories()))
                .collect(Collectors.toList());
        outputBoundary.prepareIngredientChoices(new GenerateMealOutputData.IngredientChoices(choices));
    }

    @Override
    public void loadMealSlots(LocalDate date) {
        if (date == null) {
            outputBoundary.prepareMealSlotChoices(
                    new MealSlotChoices(null, List.of(), "Select a date."));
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
        } catch (PlannedMealDataAccessException exception) {
            outputBoundary.prepareMealSlotChoices(
                    new MealSlotChoices(date, List.of(), "Could not load meal slots."));
        }
    }

    @Override
    public void saveDish(SaveDish input) {
        if (input == null || input.date == null) {
            outputBoundary.prepareSaveResult(new SaveResult(false, "Select a date."));
            return;
        }
        if (input.mealSlotId == null || input.mealSlotId.isBlank()) {
            outputBoundary.prepareSaveResult(new SaveResult(false, "Select a meal slot."));
            return;
        }

        DishSnapshot dish = input.dish;
        if (dish == null || dish.title == null || dish.title.isBlank()
                || !Double.isFinite(dish.grams) || dish.grams <= 0 || dish.nutrition == null) {
            outputBoundary.prepareSaveResult(new SaveResult(false, "Dish nutrition or weight is incomplete."));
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

            meal.addPortion(new FoodPortion(
                    "dish-" + UUID.randomUUID(), dish.title, dish.grams, dish.nutrition));
            mealPlanDataAccess.saveUpdatedPlan(updatedPlan);
            outputBoundary.prepareSaveResult(new SaveResult(true, "Dish added to meal plan."));
        } catch (PlannedMealDataAccessException exception) {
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

    @Override
    public void execute(GenerateMealInputData inputData, BooleanSupplier isCurrent) throws InterruptedException {
        if (inputData == null) {
            outputBoundary.prepareFailView(RecipeFailureReason.INVALID_REQUEST, isCurrent);
            return;
        }

        List<String> foodIds = inputData.getFoodIds();
        if (foodIds == null || foodIds.isEmpty() || foodIds.stream().anyMatch(id -> id == null || id.isBlank())) {
            outputBoundary.prepareFailView(RecipeFailureReason.INVALID_INGREDIENT_SELECTION, isCurrent);
            return;
        }

        double target = inputData.getTargetCalories();
        if (!Double.isFinite(target) || target <= 0) {
            outputBoundary.prepareFailView(RecipeFailureReason.INVALID_TARGET, isCurrent);
            return;
        }

        List<FoodItem> ingredients = new ArrayList<>(foodIds.size());
        for (String foodId : foodIds) {
            FoodItem food = foodBank.getFoodById(foodId);
            if (food == null) {
                outputBoundary.prepareFailView(RecipeFailureReason.STALE_FOOD_SELECTION, isCurrent);
                return;
            }
            ingredients.add(food);
        }

        recipeSearch.execute(new SearchRecipeInputData(ingredients, target), new SearchRecipeOutputBoundary() {
            @Override
            public void prepareSuccessView(SearchRecipeOutputData result) {
                List<GenerateMealOutputData.Recipe> recipes = result.recipes.stream()
                        .map(GenerateMealInteractor::toGeneratedRecipe)
                        .collect(Collectors.toList());
                outputBoundary.prepareSuccessView(GenerateMealOutputData.forRecipes(recipes), isCurrent);
            }

            @Override
            public void prepareFailView(String errorMessage) {
                outputBoundary.prepareFailView(RecipeFailureReason.SEARCH_FAILED, isCurrent);
            }
        });
    }

    private static GenerateMealOutputData.Recipe toGeneratedRecipe(SearchRecipeOutputData.Recipe recipe) {
        List<GenerateMealOutputData.Row> rows = recipe.rows.stream()
                .map(GenerateMealInteractor::toGeneratedRow)
                .collect(Collectors.toList());

        SearchRecipeOutputData.MainIngredients main = recipe.mainIngredients;
        List<GenerateMealOutputData.Row> mainRows = main.rows.stream()
                .map(GenerateMealInteractor::toGeneratedRow)
                .collect(Collectors.toList());

        GenerateMealOutputData.MainIngredients mainIngredients =
                new GenerateMealOutputData.MainIngredients(
                        mainRows, main.grams, main.calories,
                        main.macros.protein, main.macros.carbs, main.macros.fat);

        String saveUnavailableReason = mainIngredients.saveUnavailableReason();
        DishSnapshot dishSnapshot = null;
        if (saveUnavailableReason.isEmpty()) {
            NutritionTotals nutrition = new NutritionTotals(mainIngredients.calories,
                    mainIngredients.protein, mainIngredients.carbs, mainIngredients.fat);
            dishSnapshot = new DishSnapshot(recipe.title, mainIngredients.grams, nutrition);
        }

        return new GenerateMealOutputData.Recipe(recipe.source, recipe.title,
                recipe.missingIngredientNames, rows, recipe.calories,
                recipe.instructions, mainIngredients, dishSnapshot, saveUnavailableReason);
    }

    private static GenerateMealOutputData.Row toGeneratedRow(SearchRecipeOutputData.Row row) {
        return new GenerateMealOutputData.Row(
                row.ingredient, row.grams, row.calories, row.originalMeasure,
                row.macros.protein, row.macros.carbs, row.macros.fat);
    }
}
