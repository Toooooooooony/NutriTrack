package interface_adapter.generate_meal;

import use_case.meal_generator.generate_meal.GenerateMealOutputBoundary;
import use_case.meal_generator.generate_meal.GenerateMealOutputData;

import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.Executor;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

/** Converts meal generator output into text and rows for the Swing view. */
public final class GenerateMealPresenter implements GenerateMealOutputBoundary {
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
                        choice.getName() + " (" + format(choice.getCaloriesPer100g()) + " kcal/100 g)"))
                .collect(Collectors.toList());

        uiExecutor.execute(() -> viewModel.setIngredients(ingredients));
    }

    @Override
    public void prepareMealSlotChoices(GenerateMealOutputData.MealSlotChoices choices) {
        uiExecutor.execute(() -> viewModel.publishMealSlotChoices(choices));
    }

    @Override
    public void prepareSaveResult(GenerateMealOutputData.SaveResult result) {
        uiExecutor.execute(() -> viewModel.publishSaveResult(result));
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

    private GenerateMealViewModel.Recipe formatRecipe(GenerateMealOutputData.Recipe result) {
        String tableTitle = result.calories == null
                ? "Original recipe amounts" : "Scaled recipe amounts";
        String recipeTitle = result.title + " (" + result.source + ")";

        // Keep each message separate so the view can place it in its own label.
        String summary = result.calories == null
                ? "Complete nutrition unavailable."
                : "Main ingredients: " + format(result.calories)
                + " kcal. Seasonings are excluded from this total.";
        String missingIngredients = result.missingIngredientNames.isEmpty()
                ? ""
                : "Missing ingredients: " + String.join(", ", result.missingIngredientNames);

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

            rows.add(new GenerateMealViewModel.Row(row.ingredient, amount, formatNutrient(row.calories),
                    formatNutrient(row.protein), formatNutrient(row.carbs), formatNutrient(row.fat)));
        }

        GenerateMealOutputData.MainIngredients main = result.mainIngredients;
        List<String> dishPreview = new ArrayList<>();

        if (result.dishSnapshot != null) {
            for (GenerateMealOutputData.Row row : main.rows) {
                dishPreview.add(row.ingredient + " — " + format(row.grams) + " g");
            }
            dishPreview.add("Main ingredients: " + format(main.grams) + " g · "
                    + format(main.calories) + " kcal");
            dishPreview.add("Protein " + format(main.protein) + " g · "
                    + "Carbs " + format(main.carbs) + " g · "
                    + "Fat " + format(main.fat) + " g");
        }

        return new GenerateMealViewModel.Recipe(result.title, recipeTitle, tableTitle,
                summary, missingIngredients, rows, result.instructions,
                dishPreview, result.dishSnapshot, result.saveUnavailableReason);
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
