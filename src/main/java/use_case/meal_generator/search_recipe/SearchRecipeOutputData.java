package use_case.meal_generator.search_recipe;

import use_case.meal_generator.search_recipe.SearchRecipeDataAccessInterface.Macros;

import java.util.List;
import java.util.Objects;
import use_case.meal_generator.search_recipe.SearchRecipeOutputData.MainIngredients;

/** Carries the ranked recipe candidates returned by a successful search. */
public final class SearchRecipeOutputData {
    static final int MAX_CANDIDATES = 3;

    public final List<Recipe> recipes;

    // Compatibility fields for callers that still read one recipe.
    public final String source;
    public final String title;
    public final List<String> missingIngredientNames;
    public final List<Row> rows;
    public final Double calories;

    public SearchRecipeOutputData(List<Recipe> recipes) {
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

    public SearchRecipeOutputData(String source, String title,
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

        public Recipe(String source, String title, List<String> missingIngredientNames,
                      List<Row> rows, Double calories, String instructions) {
            this(source, title, missingIngredientNames, rows, calories, instructions,
                    new MainIngredients(List.of(), null, null, Macros.UNKNOWN));
        }

        public Recipe(String source, String title, List<String> missingIngredientNames,
                      List<Row> rows, Double calories, String instructions,
                      MainIngredients mainIngredients) {
            this.source = source;
            this.title = title;
            this.missingIngredientNames = List.copyOf(missingIngredientNames);
            this.rows = List.copyOf(rows);
            this.calories = calories;
            this.instructions = Objects.requireNonNullElse(instructions, "");
            this.mainIngredients = Objects.requireNonNull(mainIngredients);
        }
    }

    /** Main ingredient rows and unrounded totals. Unknown amounts are null. */
    public static final class MainIngredients {
        public final List<Row> rows;
        public final Double grams;
        public final Double calories;
        public final Macros macros;

        public MainIngredients(List<Row> rows, Double grams, Double calories, Macros macros) {
            this.rows = List.copyOf(rows);
            this.grams = grams;
            this.calories = calories;
            this.macros = Objects.requireNonNull(macros);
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
