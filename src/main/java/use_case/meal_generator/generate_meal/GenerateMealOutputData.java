package use_case.meal_generator.generate_meal;

import use_case.meal_generator.generate_meal.GenerateMealInputData.DishSnapshot;

import java.util.List;
import java.util.Objects;
import java.time.LocalDate;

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
        public final DishSnapshot dishSnapshot;
        public final String saveUnavailableReason;

        public Recipe(String source, String title, List<String> missingIngredientNames,
                      List<Row> rows, Double calories, String instructions) {
            this(source, title, missingIngredientNames, rows, calories, instructions,
                    NO_MAIN_INGREDIENTS, null, NO_MAIN_INGREDIENTS.saveUnavailableReason());
        }

        public Recipe(String source, String title, List<String> missingIngredientNames,
                      List<Row> rows, Double calories, String instructions,
                      MainIngredients mainIngredients, DishSnapshot dishSnapshot, String saveUnavailableReason) {
            this.source = Objects.requireNonNull(source);
            this.title = Objects.requireNonNull(title);
            this.missingIngredientNames = List.copyOf(missingIngredientNames);
            this.rows = List.copyOf(rows);
            this.calories = calories;
            this.instructions = Objects.requireNonNullElse(instructions, "");
            this.mainIngredients = Objects.requireNonNull(mainIngredients);
            this.dishSnapshot = dishSnapshot;
            this.saveUnavailableReason = Objects.requireNonNull(saveUnavailableReason);
        }
    }

    public static final class MainIngredients {
        public final List<Row> rows;
        public final Double grams;
        public final Double calories;
        public final Double protein;
        public final Double carbs;
        public final Double fat;

        public MainIngredients(List<Row> rows, Double grams, Double calories,
                               Double protein, Double carbs, Double fat) {
            this.rows = List.copyOf(rows);
            this.grams = grams;
            this.calories = calories;
            this.protein = protein;
            this.carbs = carbs;
            this.fat = fat;
        }

        public String saveUnavailableReason() {
            if (rows.isEmpty()) {
                return "No main ingredient data is available.";
            }
            if (grams == null || !Double.isFinite(grams) || grams <= 0) {
                return "Main ingredient weights are incomplete.";
            }
            if (calories == null || protein == null || carbs == null || fat == null) {
                return "Main ingredient nutrition is incomplete.";
            }
            return "";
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

        public static final class MealSlotOption {
            public final String id;
            public final String name;

            public MealSlotOption(String id, String name) {
                this.id = id;
                this.name = name;
            }
        }

        public static final class MealSlotChoices {
            public final LocalDate date;
            public final List<MealSlotOption> options;
            public final String message;

            public MealSlotChoices(LocalDate date, List<MealSlotOption> options, String message) {
                this.date = date;
                this.options = List.copyOf(options);
                this.message = message;
            }
        }

        public static final class SaveResult {
            public final boolean success;
            public final String message;

            public SaveResult(boolean success, String message) {
                this.success = success;
                this.message = message;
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
