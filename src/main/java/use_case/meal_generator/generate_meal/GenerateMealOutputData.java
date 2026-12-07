package use_case.meal_generator.generate_meal;

import entity.NutritionTotals;
import use_case.meal_generator.generate_meal.recipe_search.RecipeNutrition;

import java.util.List;
import java.util.Objects;

/** Carries the ranked recipes generated for the selected ingredients and calorie target. */
public final class GenerateMealOutputData {
    public final List<Recipe> recipes;

    // Compatibility fields for callers that still display the first recipe.
    public final String source;
    public final String title;
    public final List<String> missingIngredientNames;
    public final List<Row> rows;
    public final Double calories;

    private GenerateMealOutputData(List<Recipe> recipes) {
        this.recipes = List.copyOf(recipes);
        if (this.recipes.isEmpty()) {
            throw new IllegalArgumentException("A successful result must contain a recipe.");
        }

        Recipe first = this.recipes.get(0);
        this.source = first.source;
        this.title = first.title;
        this.missingIngredientNames = first.missingIngredientNames;
        this.rows = first.rows;
        this.calories = first.calories;
    }

    public static GenerateMealOutputData forRecipes(List<Recipe> recipes) {
        return new GenerateMealOutputData(recipes);
    }

    public static GenerateMealOutputData forRecipe(String source, String title,
                                                   List<String> missingIngredientNames,
                                                   List<Row> rows, Double calories) {
        return forRecipes(List.of(new Recipe(source, title, missingIngredientNames, rows, calories, "")));
    }

    /** Details for one generated recipe. Calories are null when scaling is unavailable. */
    public static final class Recipe {
        private static final MainIngredients NO_MAIN_INGREDIENTS =
                new MainIngredients(List.of(), null, null, null, null, null);

        public final String source;
        public final String title;
        public final List<String> missingIngredientNames;
        public final List<Row> rows;
        public final Double calories;
        public final String instructions;
        public final MainIngredients mainIngredients;
        public final MainIngredients original;
        public final RecipeNutrition nutrition;
        public final String scalingIssue;
        public final GeneratedDish generatedDish;
        public final String saveUnavailableReason;

        public Recipe(String source, String title, List<String> missingIngredientNames,
                      List<Row> rows, Double calories, String instructions) {
            this(source, title, missingIngredientNames, rows, calories, instructions,
                    NO_MAIN_INGREDIENTS, null, NO_MAIN_INGREDIENTS.saveUnavailableReason());
        }

        public Recipe(String source, String title, List<String> missingIngredientNames,
                      List<Row> rows, Double calories, String instructions,
                      MainIngredients mainIngredients, GeneratedDish generatedDish, String saveUnavailableReason) {
            this(source, title, missingIngredientNames, rows, calories, instructions, mainIngredients,
                    generatedDish, saveUnavailableReason, null, null, "");
        }

        Recipe(String source, String title, List<String> missingIngredientNames,
               List<Row> rows, Double calories, String instructions, MainIngredients mainIngredients,
               GeneratedDish generatedDish, String saveUnavailableReason,
               MainIngredients original, RecipeNutrition nutrition, String scalingIssue) {
            this.source = Objects.requireNonNull(source);
            this.title = Objects.requireNonNull(title);
            this.missingIngredientNames = List.copyOf(missingIngredientNames);
            this.rows = List.copyOf(rows);
            this.calories = calories;
            this.instructions = Objects.requireNonNullElse(instructions, "");
            this.mainIngredients = Objects.requireNonNull(mainIngredients);
            this.original = original;
            this.nutrition = nutrition;
            this.scalingIssue = scalingIssue;
            this.generatedDish = generatedDish;
            this.saveUnavailableReason = Objects.requireNonNull(saveUnavailableReason);
        }
    }

    /** The known weight and nutrition contributions for a generated dish. */
    public static final class GeneratedDish {
        public final String title;
        public final double grams;
        public final NutritionTotals nutrition;
        public final boolean partialWeight;
        public final boolean targetNotApplied;

        GeneratedDish(String title, double grams, NutritionTotals nutrition,
                      boolean partialWeight, boolean targetNotApplied) {
            this.title = title;
            this.grams = grams;
            this.nutrition = nutrition;
            this.partialWeight = partialWeight;
            this.targetNotApplied = targetNotApplied;
        }

        public boolean isIncomplete() {
            return targetNotApplied || partialWeight || !nutrition.isComplete();
        }
    }

    public static final class MainIngredients {
        public final List<Row> rows;
        public final Double grams;
        public final Double calories;
        public final Double protein;
        public final Double carbs;
        public final Double fat;
        public final NutritionTotals knownNutrition;
        public final double knownGrams;

        public MainIngredients(List<Row> rows, Double grams, Double calories,
                               Double protein, Double carbs, Double fat) {
            this(rows, grams, calories, protein, carbs, fat, null, 0);
        }

        MainIngredients(List<Row> rows, Double grams, Double calories, Double protein, Double carbs, Double fat,
                        NutritionTotals knownNutrition, double knownGrams) {
            this.rows = List.copyOf(rows);
            this.grams = grams;
            this.calories = calories;
            this.protein = protein;
            this.carbs = carbs;
            this.fat = fat;
            this.knownNutrition = knownNutrition;
            this.knownGrams = knownGrams;
        }

        public String saveUnavailableReason() {
            if (rows.isEmpty()) {
                return "No main ingredient data is available.";
            }
            if (grams == null || !Double.isFinite(grams) || grams <= 0) {
                return "Main ingredient weights are incomplete.";
            }
            if (!isKnownAmount(calories) || !isKnownAmount(protein)
                    || !isKnownAmount(carbs) || !isKnownAmount(fat)) {
                return "Main ingredient nutrition is incomplete.";
            }
            return "";
        }

        private static boolean isKnownAmount(Double value) {
            return value != null && Double.isFinite(value) && value >= 0;
        }
    }

    /** Snapshot of Food Bank choices, delivered separately from generated recipes. */
    public static final class IngredientChoices {
        private final List<Option> options;

        public IngredientChoices(List<Option> options) {
            this.options = List.copyOf(options);
        }

        public List<Option> getOptions() {
            return options;
        }
    }

    public static final class Row {
        public final String ingredient;
        public final Double grams;
        public final Double calories;
        public final String originalMeasure;
        public final Double protein;
        public final Double carbs;
        public final Double fat;

        public Row(String ingredient, Double grams, Double calories, String originalMeasure) {
            this(ingredient, grams, calories, originalMeasure, null, null, null);
        }

        public Row(String ingredient, Double grams, Double calories, String originalMeasure,
                   Double protein, Double carbs, Double fat) {
            this.ingredient = Objects.requireNonNull(ingredient);
            this.grams = grams;
            this.calories = calories;
            this.originalMeasure = Objects.requireNonNullElse(originalMeasure, "");
            this.protein = protein;
            this.carbs = carbs;
            this.fat = fat;
        }
    }

    /** Holds the ID, name, and calories per 100 grams of a Food Bank item. */
    public static final class Option {
        private final String foodId;
        private final String name;
        private final double caloriesPer100g;

        public Option(String foodId, String name, double caloriesPer100g) {
            this.foodId = foodId;
            this.name = name;
            this.caloriesPer100g = caloriesPer100g;
        }

        public String getFoodId() {
            return foodId;
        }

        public String getName() {
            return name;
        }

        public double getCaloriesPer100g() {
            return caloriesPer100g;
        }
    }
}
