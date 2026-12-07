package use_case.meal_generator.generate_meal.recipe_search;

import java.util.List;
import java.util.Objects;
import use_case.meal_generator.generate_meal.recipe_search.RecipeSearchDataAccessInterface.Macros;

/** Carries the ranked recipe candidates returned by a successful search. */
public final class RecipeSearchOutputData {
    static final int MAX_CANDIDATES = 3;

    public final List<Recipe> recipes;

    // Compatibility fields for callers that still read one recipe.
    public final String source;
    public final String title;
    public final List<String> missingIngredientNames;
    public final List<Row> rows;
    public final Double calories;

    public RecipeSearchOutputData(List<Recipe> recipes) {
        this.recipes = List.copyOf(recipes);
        if (this.recipes.isEmpty() || this.recipes.size() > MAX_CANDIDATES) {
            throw new IllegalArgumentException(
                    "A successful search must contain between one and three recipes.");
        }

        Recipe first = this.recipes.get(0);
        this.source = first.source;
        this.title = first.title;
        this.missingIngredientNames = first.missingIngredientNames;
        this.rows = first.rows;
        this.calories = first.calories;
    }

    public RecipeSearchOutputData(String source, String title,
                                  List<String> missingIngredientNames,
                                  List<Row> rows, Double calories) {
        this(List.of(new Recipe(source, title, missingIngredientNames, rows, calories, "")));
    }

    /** Details for one candidate. Calories are null when scaling is unavailable. */
    public static final class Recipe {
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

        public Recipe(String source, String title, List<String> missingIngredientNames,
                      List<Row> rows, Double calories, String instructions) {
            this(source, title, missingIngredientNames, rows, calories, instructions,
                    new MainIngredients(List.of(), null, null, Macros.UNKNOWN));
        }

        public Recipe(String source, String title, List<String> missingIngredientNames,
                      List<Row> rows, Double calories, String instructions,
                      MainIngredients mainIngredients) {
            this(source, title, missingIngredientNames, rows, calories, instructions, mainIngredients, null, null, "");
        }

        Recipe(String source, String title, List<String> missingIngredientNames,
               List<Row> rows, Double calories, String instructions, MainIngredients mainIngredients,
               MainIngredients original, RecipeNutrition nutrition, String scalingIssue) {
            this.source = source;
            this.title = title;
            this.missingIngredientNames = List.copyOf(missingIngredientNames);
            this.rows = List.copyOf(rows);
            this.calories = calories;
            this.instructions = Objects.requireNonNullElse(instructions, "");
            this.mainIngredients = Objects.requireNonNull(mainIngredients);
            this.original = original;
            this.nutrition = nutrition;
            this.scalingIssue = scalingIssue;
        }
    }

    /** Main ingredient rows and unrounded totals. Unknown amounts are null. */
    public static final class MainIngredients {
        public final List<Row> rows;
        public final Double grams;
        public final Double calories;
        public final Macros macros;
        public final boolean validRange;

        public MainIngredients(List<Row> rows, Double grams, Double calories, Macros macros) {
            this(rows, grams, calories, macros, true);
        }

        MainIngredients(List<Row> rows, Double grams, Double calories, Macros macros, boolean validRange) {
            this.rows = List.copyOf(rows);
            this.grams = grams;
            this.calories = calories;
            this.macros = Objects.requireNonNull(macros);
            this.validRange = validRange;
        }
    }

    public static final class Row {
        public final String ingredient;
        public final Double grams;
        public final Double calories;
        public final String originalMeasure;
        public final Macros macros;

        public Row(String ingredient, Double grams, Double calories, String originalMeasure) {
            this(ingredient, grams, calories, originalMeasure, Macros.UNKNOWN);
        }

        public Row(String ingredient, Double grams, Double calories, String originalMeasure, Macros macros) {
            this.ingredient = Objects.requireNonNull(ingredient);
            this.grams = grams;
            this.calories = calories;
            this.originalMeasure = Objects.requireNonNullElse(originalMeasure, "");
            this.macros = Objects.requireNonNull(macros);
        }
    }
}
