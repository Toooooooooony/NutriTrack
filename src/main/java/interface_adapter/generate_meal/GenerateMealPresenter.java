package interface_adapter.generate_meal;

import use_case.meal_generator.generate_meal.GenerateMealOutputBoundary;
import use_case.meal_generator.generate_meal.GenerateMealOutputData;
import use_case.meal_generator.save_generated_dish.SaveGeneratedDishOutputBoundary;
import use_case.meal_generator.save_generated_dish.SaveGeneratedDishOutputData;

import use_case.meal_generator.generate_meal.recipe_search.RecipeNutrition;
import entity.NutritionTotals;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

/** Converts meal generator output into text and rows for the Swing view. */
public final class GenerateMealPresenter implements GenerateMealOutputBoundary, SaveGeneratedDishOutputBoundary {
    private final GenerateMealViewModel viewModel;
    private final Executor uiExecutor;

    public GenerateMealPresenter(GenerateMealViewModel viewModel, Executor uiExecutor) {
        this.viewModel = viewModel;
        this.uiExecutor = uiExecutor;
    }

    @Override
    public void prepareIngredientChoices(GenerateMealOutputData.IngredientChoices choices) {
        List<GenerateMealViewModel.Ingredient> ingredients = choices.getOptions().stream()
                .map(choice -> new GenerateMealViewModel.Ingredient(
                        choice.getFoodId(),
                        choice.getName(),
                        format(choice.getCaloriesPer100g()) + " kcal/100 g"))
                .collect(Collectors.toList());

        uiExecutor.execute(() -> viewModel.setIngredients(ingredients));
    }

    @Override
    public void prepareMealSlotChoices(SaveGeneratedDishOutputData.MealSlotChoices choices) {
        List<GenerateMealViewModel.MealSlotOption> options = choices.options.stream()
                .map(option -> new GenerateMealViewModel.MealSlotOption(option.id, option.name))
                .collect(Collectors.toList());
        GenerateMealViewModel.MealSlotChoices selection =
                new GenerateMealViewModel.MealSlotChoices(choices.date, options, choices.message);
        uiExecutor.execute(() -> viewModel.publishMealSlotChoices(selection));
    }

    @Override
    public void prepareSaveResult(SaveGeneratedDishOutputData.SaveResult result) {
        GenerateMealViewModel.SaveResult feedback = new GenerateMealViewModel.SaveResult(result.success, result.message);
        uiExecutor.execute(() -> viewModel.publishSaveResult(feedback));
    }

    @Override
    public void prepareFailView(RecipeFailureReason reason, BooleanSupplier isCurrent) {
        String message;
        switch (reason) {
            case INVALID_REQUEST:
                message = "Recipe search information is required.";
                break;
            case INVALID_INGREDIENT_SELECTION:
                message = "Select at least one valid ingredient.";
                break;
            case INVALID_TARGET:
                message = "Enter a positive, finite calorie target.";
                break;
            case STALE_FOOD_SELECTION:
                message = "A selected ingredient is no longer in your Food Bank. "
                        + "Refresh the ingredient list and try again.";
                break;
            case SEARCH_FAILED:
            default:
                message = "No recipe could be loaded. "
                        + "Try different ingredients or try again later.";
                break;
        }

        publishResult(List.of(), "Could not generate a meal. " + message, isCurrent);
    }

    @Override
    public void prepareSuccessView(GenerateMealOutputData result, BooleanSupplier isCurrent) {
        List<GenerateMealViewModel.Recipe> recipes = result.recipes.stream()
                .map(this::formatRecipe)
                .collect(Collectors.toList());
        publishResult(recipes, "", isCurrent);
    }

    @Override
    public void prepareIngredientCorrection(int recipeIndex, RecipeNutrition previous,
                                            GenerateMealOutputData.Recipe recipe, String message) {
        GenerateMealViewModel.Recipe corrected = recipe == null ? null : formatRecipe(recipe);
        uiExecutor.execute(() -> viewModel.publishIngredientCorrection(recipeIndex, previous, corrected, message));
    }

    private GenerateMealViewModel.Recipe formatRecipe(GenerateMealOutputData.Recipe result) {
        String tableTitle = result.calories == null
                ? "Original recipe amounts" : "Scaled recipe amounts";
        String recipeTitle = result.title + " (" + result.source + ")";

        String originalSummary = result.original == null ? "" : "Original main ingredients · " + totals(result.original.knownNutrition);
        String summary;
        if (result.original == null) {
            summary = result.calories == null ? "Complete nutrition unavailable."
                    : "Recipe total · " + format(result.calories) + " kcal";
        } else if (result.calories == null) {
            summary = "Calorie target not applied · " + result.scalingIssue;
        } else {
            summary = "Adjusted serving · " + totals(result.mainIngredients.knownNutrition);
        }
        String missingIngredients = result.missingIngredientNames.isEmpty()
                ? ""
                : (result.nutrition == null ? "Missing ingredients: " : "Needs correction · ")
                + String.join(", ", result.missingIngredientNames);

        GenerateMealOutputData.MainIngredients main = result.mainIngredients;
        var savedIngredientNames = main.rows.stream().map(row -> row.ingredient).collect(Collectors.toSet());
        List<GenerateMealViewModel.Row> rows = new ArrayList<>();
        for (GenerateMealOutputData.Row row : result.rows) {
            String amount;
            if (row.grams != null) {
                amount = format(row.grams) + " g";
            } else if (row.originalMeasure.isBlank()) {
                amount = "—";
            } else {
                amount = row.originalMeasure;
                // Some measures remain unchanged even when the main ingredients are scaled.
                if (result.calories != null && !amount.endsWith(" (original)")) {
                    amount += " (original)";
                }
            }

            String ingredient = result.nutrition != null && !savedIngredientNames.contains(row.ingredient)
                    ? row.ingredient + " (supplementary)" : row.ingredient;
            rows.add(new GenerateMealViewModel.Row(ingredient, amount, formatNutrient(row.calories),
                    formatNutrient(row.protein), formatNutrient(row.carbs), formatNutrient(row.fat)));
        }

        List<String> dishPreview = new ArrayList<>();

        if (result.generatedDish != null) {
            var dish = result.generatedDish;
            String serving = result.calories == null ? "Partial original portion"
                    : dish.isIncomplete() ? "Adjusted serving · partial data" : "Adjusted serving";
            dishPreview.add(serving + " · " + totals(dish.nutrition));
            if (result.calories == null) {
                dishPreview.add(summary);
            }
            if (result.rows.size() > main.rows.size()) {
                dishPreview.add("Saved subtotal covers main ingredients only.");
            }
            for (GenerateMealOutputData.Row row : main.rows) {
                dishPreview.add(row.ingredient + " — " + (row.grams == null ? "weight unknown" : format(row.grams) + " g"));
            }
        }

        List<GenerateMealViewModel.IngredientDetails> details = result.nutrition == null ? List.of()
                : result.nutrition.ingredients.stream().map(this::formatIngredientDetails).collect(Collectors.toList());
        return new GenerateMealViewModel.Recipe(result.title, recipeTitle, tableTitle,
                summary, missingIngredients, rows, result.instructions, dishPreview,
                result.generatedDish, result.saveUnavailableReason, originalSummary, result.calories != null,
                details, result.nutrition);
    }

    private String totals(NutritionTotals known) {
        if (known == null) {
            return "Totals unavailable";
        }
        return amount(known, NutritionTotals.MISSING_CALORIES, known.getCalories()) + " kcal · Protein "
                + amount(known, NutritionTotals.MISSING_PROTEIN, known.getProtein()) + " g · Carbs "
                + amount(known, NutritionTotals.MISSING_CARBS, known.getCarbs()) + " g · Fat "
                + amount(known, NutritionTotals.MISSING_FAT, known.getFat()) + " g";
    }

    private String amount(NutritionTotals nutrition, int flag, double value) {
        return format(value) + (nutrition.isKnown(flag) ? "" : " known");
    }

    private GenerateMealViewModel.IngredientDetails formatIngredientDetails(RecipeNutrition.Ingredient ingredient) {
        String weightStatus;
        switch (ingredient.weightSource) {
            case DIRECT:
                weightStatus = "Direct conversion";
                break;
            case PROVIDER_ESTIMATE:
                weightStatus = "Provider estimate";
                break;
            case LOCAL_ESTIMATE:
                weightStatus = "Reference estimate";
                break;
            case USER_PROVIDED:
                weightStatus = "User-provided";
                break;
            default:
                weightStatus = "Unresolved";
        }
        String nutritionStatus;
        if (ingredient.nutritionComplete()) {
            nutritionStatus = "Complete";
        } else if (ingredient.caloriesPer100g == null && ingredient.macrosPer100g.protein == null
                && ingredient.macrosPer100g.carbs == null && ingredient.macrosPer100g.fat == null) {
            nutritionStatus = "Unresolved";
        } else {
            nutritionStatus = "Incomplete";
        }
        if (ingredient.manualNutrition) {
            nutritionStatus += " (user edited)";
        }
        return new GenerateMealViewModel.IngredientDetails(ingredient.measure,
                weightStatus, nutritionStatus, List.of(input(ingredient.grams), input(ingredient.caloriesPer100g),
                input(ingredient.macrosPer100g.protein), input(ingredient.macrosPer100g.carbs),
                input(ingredient.macrosPer100g.fat)));
    }

    private static String input(Double value) {
        return value == null ? "" : value.toString();
    }

    private void publishResult(List<GenerateMealViewModel.Recipe> recipes, String searchMessage,
                               BooleanSupplier isCurrent) {
        uiExecutor.execute(() -> {
            if (isCurrent.getAsBoolean()) {
                viewModel.setResult(recipes, searchMessage);
            }
        });
    }

    private String formatNutrient(Double value) {
        return value == null ? "—" : format(value);
    }

    private String format(double value) {
        String pattern = (value > 0 && value < 0.01) || value >= 1e7 ? "0.##E0" : "0.##";
        return new DecimalFormat(pattern, DecimalFormatSymbols.getInstance(Locale.ROOT))
                .format(value);
    }
}
