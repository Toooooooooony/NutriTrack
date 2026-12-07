package use_case.meal_generator.generate_meal.recipe_search;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import use_case.meal_generator.generate_meal.recipe_search.RecipeSearchHelper.IngredientNames;
import java.util.stream.Collectors;
import use_case.meal_generator.generate_meal.recipe_search.RecipeSearchDataAccessInterface.Macros;
import use_case.meal_generator.generate_meal.recipe_search.RecipeSearchOutputData.MainIngredients;
import use_case.meal_generator.generate_meal.recipe_search.RecipeSearchOutputData.Recipe;
import use_case.meal_generator.generate_meal.recipe_search.RecipeSearchOutputData.Row;

/** The original portion and nutrition references for a recipe, independent of its adjusted serving. */
public final class RecipeNutrition {
    // Preserve the classification used for saved generated dishes before inline editing.
    private static final Set<String> SEASONINGS = Set.of("salt", "pepper", "black pepper", "sugar", "honey",
            "mint", "fresh mint", "lime", "lime juice", "sake");

    public enum WeightSource { DIRECT, PROVIDER_ESTIMATE, LOCAL_ESTIMATE, USER_PROVIDED, UNRESOLVED }

    public static final class Ingredient {
        public final String name;
        public final String measure;
        public final Double grams;
        public final WeightSource weightSource;
        public final Double caloriesPer100g;
        public final Macros macrosPer100g;
        public final boolean manualNutrition;
        private final Double knownPortionCalories;
        private final Macros knownPortionMacros;

        Ingredient(String name, String measure, Double grams, WeightSource weightSource,
                   Double caloriesPer100g, Macros macrosPer100g, boolean manualNutrition,
                   Double knownPortionCalories, Macros knownPortionMacros) {
            this.name = name;
            this.measure = measure;
            this.grams = grams;
            this.weightSource = weightSource;
            this.caloriesPer100g = caloriesPer100g;
            this.macrosPer100g = macrosPer100g;
            this.manualNutrition = manualNutrition;
            this.knownPortionCalories = knownPortionCalories;
            this.knownPortionMacros = knownPortionMacros;
        }

        private Row portion(double factor) {
            if (grams == null) {
                return new Row(name, null,
                        knownPortionCalories == null ? null : validTotal(knownPortionCalories * factor),
                        measure, knownPortionMacros.scale(factor));
            }
            double weight = grams * factor;
            double servings = weight / 100;
            return new Row(name, positive(weight) ? weight : null,
                    !positive(weight) || caloriesPer100g == null ? null : validTotal(caloriesPer100g * servings),
                    measure, macrosPer100g.scale(servings));
        }

        public boolean nutritionComplete() {
            return caloriesPer100g != null && macrosPer100g.isComplete();
        }
    }

    final String source;
    final String title;
    final String instructions;
    final double target;
    public final List<Ingredient> ingredients;

    RecipeNutrition(String source, String title, String instructions, double target,
                    List<Ingredient> ingredients) {
        this.source = source;
        this.title = title;
        this.instructions = instructions;
        this.target = target;
        this.ingredients = List.copyOf(ingredients);
    }

    /** A row index identifies the original ingredient, even when recipe names repeat. */
    public Recipe correct(int row, Double grams, Double calories, Double protein, Double carbs, Double fat) {
        if (row < 0 || row >= ingredients.size() || (grams != null && !positive(grams))
                || !validInput(calories) || !validInput(protein) || !validInput(carbs) || !validInput(fat)) {
            throw new IllegalArgumentException("Enter a positive weight and nonnegative nutrition values, or leave unknown fields blank.");
        }
        Ingredient previous = ingredients.get(row);
        WeightSource weightSource = grams == null ? WeightSource.UNRESOLVED
                : Objects.equals(grams, previous.grams) ? previous.weightSource : WeightSource.USER_PROVIDED;
        boolean manualNutrition = previous.manualNutrition || !Objects.equals(calories, previous.caloriesPer100g)
                || !Objects.equals(protein, previous.macrosPer100g.protein)
                || !Objects.equals(carbs, previous.macrosPer100g.carbs)
                || !Objects.equals(fat, previous.macrosPer100g.fat);
        Macros macros = new Macros(protein, carbs, fat);
        // With a weight for the original portion, retained provider values now have a per-100 g basis.
        if (previous.grams == null && grams != null) {
            if (calories == null && previous.knownPortionCalories != null) {
                calories = validTotal(previous.knownPortionCalories * (100 / grams));
            }
            macros = macros.withFallback(previous.knownPortionMacros.scale(100 / grams));
        }
        List<Ingredient> corrected = new ArrayList<>(ingredients);
        corrected.set(row, new Ingredient(previous.name, previous.measure, grams, weightSource, calories,
                macros, manualNutrition, grams == null ? previous.knownPortionCalories : null,
                grams == null ? previous.knownPortionMacros : Macros.UNKNOWN));
        return new RecipeNutrition(source, title, instructions, target, corrected).calculate();
    }

    Recipe calculate() {
        List<Row> originalRows = portions(1);
        MainIngredients original = mainTotals(originalRows);
        List<String> unresolvedMain = new ArrayList<>();
        for (int index = 0; index < ingredients.size(); index++) {
            Ingredient ingredient = ingredients.get(index);
            if (!isMainIngredient(ingredient.name)) {
                continue;
            }
            if (originalRows.get(index).grams == null) {
                unresolvedMain.add(ingredient.name + " weight");
            }
            if (ingredient.caloriesPer100g == null || originalRows.get(index).calories == null) {
                unresolvedMain.add(ingredient.name + " calories");
            }
        }

        String scalingIssue = unresolvedMain.isEmpty() ? "No positive finite main-ingredient calorie ratio"
                : "Resolve " + String.join(", ", unresolvedMain);
        List<Row> displayedRows = originalRows;
        MainIngredients displayed = original;
        Double adjustedCalories = null;
        if (unresolvedMain.isEmpty() && original.grams != null
                && original.calories != null && positive(original.calories)) {
            double ratio = target / original.calories;
            if (positive(ratio)) {
                List<Row> adjustedRows = portions(ratio);
                MainIngredients candidate = mainTotals(adjustedRows);
                if (candidate.grams != null && candidate.calories != null && positive(candidate.calories)) {
                    displayedRows = adjustedRows;
                    displayed = candidate;
                    adjustedCalories = candidate.calories;
                    scalingIssue = "";
                }
            }
        }
        List<String> missing = ingredients.stream()
                .filter(ingredient -> ingredient.grams == null || !ingredient.nutritionComplete())
                .map(ingredient -> ingredient.name)
                .distinct()
                .collect(Collectors.toList());
        return new Recipe(source, title, missing, displayedRows, adjustedCalories,
                instructions, displayed, original, this, scalingIssue);
    }

    private static boolean isMainIngredient(String name) {
        String key = IngredientNames.ingredientKey(name);
        return !SEASONINGS.contains(key) && !key.endsWith(" oil")
                && !key.endsWith(" sauce") && !key.endsWith(" vinegar");
    }

    private List<Row> portions(double factor) {
        return ingredients.stream().map(ingredient -> ingredient.portion(factor)).collect(Collectors.toList());
    }

    private MainIngredients mainTotals(List<Row> portions) {
        List<Row> rows = new ArrayList<>();
        Double grams = 0.0;
        Double calories = 0.0;
        Macros macros = new Macros(0.0, 0.0, 0.0);
        boolean validRange = true;
        for (int index = 0; index < ingredients.size(); index++) {
            Ingredient ingredient = ingredients.get(index);
            if (!isMainIngredient(ingredient.name)) {
                continue;
            }
            Row row = portions.get(index);
            rows.add(row);
            if (ingredient.grams != null) {
                validRange &= row.grams != null
                        && (ingredient.caloriesPer100g == null || row.calories != null)
                        && (ingredient.macrosPer100g.protein == null || row.macros.protein != null)
                        && (ingredient.macrosPer100g.carbs == null || row.macros.carbs != null)
                        && (ingredient.macrosPer100g.fat == null || row.macros.fat != null);
            }
            grams = sum(grams, row.grams);
            calories = sum(calories, row.calories);
            macros = macros.plus(row.macros);
        }
        return new MainIngredients(rows, grams, calories, macros, validRange);
    }

    private static Double sum(Double first, Double second) {
        return first == null || second == null ? null : validTotal(first + second);
    }

    private static Double validTotal(double value) {
        return Double.isFinite(value) && value >= 0 ? value : null;
    }

    private static boolean validInput(Double value) {
        return value == null || validTotal(value) != null;
    }

    static boolean positive(double value) {
        return Double.isFinite(value) && value > 0;
    }
}
