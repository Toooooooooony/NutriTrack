package use_case.meal_generator.search_recipe;

import entity.FoodItem;
import entity.NutritionTotals;
import use_case.meal_generator.search_recipe.SearchRecipeDataAccessInterface.Macros;
import use_case.meal_generator.search_recipe.SearchRecipeDataAccessInterface.PortionDataAccess;
import use_case.meal_generator.search_recipe.SearchRecipeDataAccessInterface.PortionDataAccess.Estimate;
import use_case.meal_generator.search_recipe.SearchRecipeDataAccessInterface.RecipeDetails;
import use_case.meal_generator.search_recipe.SearchRecipeOutputData.MainIngredients;
import use_case.meal_generator.search_recipe.SearchRecipeOutputData.Recipe;
import use_case.meal_generator.search_recipe.SearchRecipeOutputData.Row;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Coordinates recipe providers, ranks their matches, and asks the scaler to calculate portions. */
public final class SearchRecipeInteractor implements SearchRecipeInputBoundary {
    private static final Logger LOGGER = Logger.getLogger(SearchRecipeInteractor.class.getName());
    private final List<SearchRecipeDataAccessInterface> gateways;
    private final RecipeScaler scaler;

    public SearchRecipeInteractor(List<SearchRecipeDataAccessInterface> gateways, PortionDataAccess portionGateway) {
        this.gateways = List.copyOf(gateways);
        this.scaler = new RecipeScaler(portionGateway);
    }

    @Override
    public void execute(SearchRecipeInputData inputData, SearchRecipeOutputBoundary outputBoundary)
            throws InterruptedException {
        SearchRecipeOutputData result;
        try {
            result = search(inputData.getFoods(), inputData.getTargetCalories());
        } catch (IOException exception) {
            outputBoundary.prepareFailView(exception.getMessage());
            return;
        }
        outputBoundary.prepareSuccessView(result);
    }

    private SearchRecipeOutputData search(List<FoodItem> foods, double targetCalories)
            throws IOException, InterruptedException {
        Map<String, List<FoodItem>> selectedByTerm = new LinkedHashMap<>();
        for (FoodItem food : foods) {
            selectedByTerm.computeIfAbsent(IngredientNames.selectedIngredientKey(food.getName()),
                    ignored -> new ArrayList<>()).add(food);
        }
        List<String> terms = List.copyOf(selectedByTerm.keySet());
        // Start provider searches in parallel so each can run independently.
        List<CompletableFuture<List<SearchRecipeDataAccessInterface.Match>>> searches = new ArrayList<>();
        for (SearchRecipeDataAccessInterface gateway : gateways) {
            searches.add(searchAsync(gateway, terms));
        }

        List<RankedMatch> candidates = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        for (int priority = 0; priority < searches.size(); priority++) {
            SearchRecipeDataAccessInterface gateway = gateways.get(priority);
            try {
                for (SearchRecipeDataAccessInterface.Match match : searches.get(priority).get()) {
                    RankedMatch ranked = new RankedMatch(gateway, match, priority, selectedByTerm);
                    if (match.ingredients.isEmpty() || ranked.used > 0) {
                        candidates.add(ranked);
                    }
                }
            } catch (ExecutionException exception) {
                errors.add(gateway.source() + " search failed.");
                LOGGER.log(Level.FINE, "Recipe search failed for " + gateway.source(), exception.getCause());
            }
        }
        if (candidates.isEmpty()) {
            String details = errors.isEmpty() ? "" : " " + String.join(" ", errors);
            throw new IOException("No recipes found for your selected foods." + details);
        }
        // Prefer a full match from the first provider, then rank by overlap, provider order, and missing items.
        candidates.sort(Comparator
                .comparing((RankedMatch recipe) -> !(recipe.priority == 0 && recipe.used == terms.size()))
                .thenComparing(Comparator.comparingInt((RankedMatch recipe) -> recipe.used).reversed())
                .thenComparingInt(recipe -> recipe.priority)
                .thenComparingInt(recipe -> recipe.missingCount));

        List<Recipe> scaledRecipes = new ArrayList<>();
        List<Recipe> originalRecipes = new ArrayList<>();
        for (RankedMatch candidate : candidates) {
            try {
                RecipeDetails details = candidate.gateway.loadRecipeDetails(candidate.match);
                if (details.ingredients.isEmpty()
                        || countMatches(details.ingredients, selectedByTerm.keySet()) == 0) {
                    continue;
                }
                List<RecipeScaler.MeasuredIngredient> ingredients = new ArrayList<>();
                Set<String> missing = new LinkedHashSet<>();
                for (SearchRecipeDataAccessInterface.Ingredient detail : details.ingredients) {
                    FoodItem selectedFood = selectedFood(detail.name, selectedByTerm);
                    if (selectedFood == null) {
                        missing.add(detail.name);
                    }
                    ingredients.add(new RecipeScaler.MeasuredIngredient(detail, selectedFood));
                }
                Recipe recipe = scaler.scale(candidate.gateway.source(), candidate.match.title,
                        ingredients, List.copyOf(missing), targetCalories, details.instructions);
                if (recipe.calories == null) {
                    if (originalRecipes.size() < SearchRecipeOutputData.MAX_CANDIDATES) {
                        originalRecipes.add(recipe);
                    }
                } else {
                    scaledRecipes.add(recipe);
                    if (scaledRecipes.size() == SearchRecipeOutputData.MAX_CANDIDATES) {
                        return new SearchRecipeOutputData(scaledRecipes);
                    }
                }
            } catch (IOException exception) {
                LOGGER.log(Level.FINE, "Could not load recipe from " + candidate.gateway.source(), exception);
            }
        }
        int remaining = SearchRecipeOutputData.MAX_CANDIDATES - scaledRecipes.size();
        scaledRecipes.addAll(originalRecipes.subList(0, Math.min(remaining, originalRecipes.size())));
        if (scaledRecipes.isEmpty()) {
            throw new IOException("Found recipes, but could not load matching ingredients.");
        }
        return new SearchRecipeOutputData(scaledRecipes);
    }

    private static CompletableFuture<List<SearchRecipeDataAccessInterface.Match>> searchAsync(
            SearchRecipeDataAccessInterface gateway, List<String> terms) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return gateway.findRecipes(terms);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
                throw new CompletionException(exception);
            } catch (IOException exception) {
                throw new CompletionException(exception);
            }
        }).orTimeout(12, TimeUnit.SECONDS);
    }

    private static int countMatches(List<SearchRecipeDataAccessInterface.Ingredient> ingredients, Set<String> selectedTerms) {
        Set<String> matched = new LinkedHashSet<>();
        for (SearchRecipeDataAccessInterface.Ingredient ingredient : ingredients) {
            String key = IngredientNames.matchingIngredientKey(ingredient.name, selectedTerms);
            if (selectedTerms.contains(key)) {
                matched.add(key);
            }
        }
        return matched.size();
    }

    private static FoodItem selectedFood(String name, Map<String, List<FoodItem>> selectedByTerm) {
        String key = IngredientNames.ingredientKey(name);
        for (List<FoodItem> options : selectedByTerm.values()) {
            for (FoodItem option : options) {
                if (IngredientNames.ingredientKey(option.getName()).equals(key)) {
                    return option;
                }
            }
        }
        List<FoodItem> options = selectedByTerm.getOrDefault(key, List.of());
        return options.size() == 1 ? options.get(0) : null;
    }

    private static final class RankedMatch {
        final SearchRecipeDataAccessInterface gateway;
        final SearchRecipeDataAccessInterface.Match match;
        final int priority;
        final int used;
        final int missingCount;

        RankedMatch(SearchRecipeDataAccessInterface gateway, SearchRecipeDataAccessInterface.Match match, int priority,
                    Map<String, List<FoodItem>> selectedByTerm) {
            this.gateway = gateway;
            this.match = match;
            this.priority = priority;
            if (match.ingredients.isEmpty()) {
                used = match.matchedTerms;
                missingCount = match.missingNames.size();
            } else {
                used = countMatches(match.ingredients, selectedByTerm.keySet());
                missingCount = (int) match.ingredients.stream()
                        .filter(ingredient -> selectedFood(ingredient.name, selectedByTerm) == null)
                        .count();
            }
        }
    }


    /** Normalizes food names so Food Bank items and external recipe ingredients can be matched consistently. */
    private static final class IngredientNames {
        private IngredientNames() {
        }

        private static final Map<String, String> INGREDIENT_ALIASES = Map.ofEntries(
                Map.entry("eggs", "egg"),
                Map.entry("large egg", "egg"),
                Map.entry("large eggs", "egg"),
                Map.entry("whole egg", "egg"),
                Map.entry("egg whole raw fresh", "egg"),

                Map.entry("tomatoes", "tomato"),
                Map.entry("tomato raw", "tomato"),
                Map.entry("tomatoes raw", "tomato"),
                Map.entry("roma tomato", "tomato"),
                Map.entry("roma tomatoes", "tomato"),
                Map.entry("plum tomato", "tomato"),
                Map.entry("plum tomatoes", "tomato"),

                Map.entry("chicken breasts", "chicken breast"),
                Map.entry("chicken breast raw", "chicken breast"),
                Map.entry("chicken breasts raw", "chicken breast"),
                Map.entry("chicken broilers or fryers breast meat only raw", "chicken breast")
        );

        static String ingredientKey(String value) {
            String name = value.toLowerCase(Locale.ROOT)
                    .replaceAll("[,_-]+", " ")
                    .replaceAll("\\s+", " ")
                    .strip();
            if (name.matches("fish salmon(?: [a-z]+)* raw")) {
                return "salmon";
            }
            if (name.matches("eggs?(?: [a-z0-9]+)* egg whole(?: raw(?: fresh)?)?")) {
                return "egg";
            }
            return INGREDIENT_ALIASES.getOrDefault(name, name);
        }

        // Use the base ingredient name for searches when the saved name contains qualifiers.
        static String selectedIngredientKey(String foodName) {
            String key = ingredientKey(foodName);

            if (foodName.contains(",")) {
                String firstPart = foodName.substring(0, foodName.indexOf(',')).strip();
                if (key.equals(foodName.toLowerCase(Locale.ROOT)
                        .replaceAll("[,_-]+", " ")
                        .replaceAll("\\s+", " ")
                        .strip())) {
                    return ingredientKey(firstPart);
                }
            }
            return key;
        }

        static String matchingIngredientKey(
                String recipeIngredient, Set<String> selectedTerms) {
            String recipeKey = ingredientKey(recipeIngredient);
            if (selectedTerms.contains(recipeKey)) {
                return recipeKey;
            }

            String ingredientWords = " " + recipeKey + " ";
            for (String selectedKey : selectedTerms) {
                if (ingredientWords.contains(" " + selectedKey + " ")) {
                    return selectedKey;
                }
            }
            return recipeKey;
        }

    }

    /** Calculates portions for the calorie target and retains original amounts when scaling is unavailable. */
    private static final class RecipeScaler {
        private static final Pattern MASS = Pattern.compile(
                "^(\\d+(?:\\.\\d+)?)\\s*(g|grams?|kg|kilograms?|oz|ounces?|lbs?|pounds?)$",
                Pattern.CASE_INSENSITIVE);
        private final PortionDataAccess portionGateway;

        RecipeScaler(PortionDataAccess portionGateway) {
            this.portionGateway = portionGateway;
        }

        Recipe scale(String source, String title, List<MeasuredIngredient> ingredients,
                     List<String> missing, double target, String instructions)
                throws InterruptedException {
            List<Row> originalRows = new ArrayList<>();
            List<String> missingLines = new ArrayList<>();

            for (MeasuredIngredient ingredient : ingredients) {
                double weight = gramsForMeasure(ingredient);
                Double grams = Double.isFinite(weight) && weight > 0 ? weight : null;
                Double kcal = caloriesForPortion(ingredient, grams);
                if (isMainIngredient(ingredient.name) && (grams == null || kcal == null)) {
                    missingLines.add(recipeLine(ingredient));
                }
                originalRows.add(new Row(ingredient.name, grams, kcal, ingredient.measure,
                        macrosForPortion(ingredient, grams)));
            }

            // Request estimates for main ingredients whose weight or calories are still unknown.
            Map<String, Estimate> estimates = estimateRecipePortions(missingLines);
            double mainTotal = 0;
            boolean allMainAmountsKnown = true;

            for (int i = 0; i < originalRows.size(); i++) {
                MeasuredIngredient ingredient = ingredients.get(i);
                if (!isMainIngredient(ingredient.name)) {
                    continue;
                }

                Row row = originalRows.get(i);
                Double grams = row.grams;
                Double kcal = row.calories;
                Macros macros = row.macros;
                Estimate estimate = estimates.get(recipeLine(ingredient));

                if (estimate != null && Double.isFinite(estimate.grams) && estimate.grams > 0) {
                    if (grams == null) {
                        grams = estimate.grams;
                    }
                    kcal = caloriesForPortion(ingredient, grams);
                    if (kcal == null && estimate.calories != null) {
                        kcal = estimate.calories * (grams / estimate.grams);
                    }
                    macros = macrosForPortion(ingredient, grams)
                            .withFallback(estimate.macros.scale(grams / estimate.grams));
                }

                if (grams == null || kcal == null || !Double.isFinite(kcal) || kcal < 0) {
                    allMainAmountsKnown = false;
                } else {
                    mainTotal += kcal;
                }
                originalRows.set(i, new Row(row.ingredient, grams, kcal, row.originalMeasure, macros));
            }

            if (!allMainAmountsKnown || !Double.isFinite(mainTotal) || mainTotal <= 0) {
                return buildRecipe(source, title, missing, originalRows, null, instructions);
            }

            double factor = target / mainTotal;
            if (!Double.isFinite(factor) || factor <= 0) {
                return buildRecipe(source, title, missing, originalRows, null, instructions);
            }
            List<Row> scaledRows = new ArrayList<>();
            double scaledMainTotal = 0;
            for (Row row : originalRows) {
                if (row.grams == null) {
                    scaledRows.add(row);
                    continue;
                }
                double grams = row.grams * factor;
                Double kcal = row.calories == null ? null : row.calories * factor;
                if (!Double.isFinite(grams) || grams <= 0) {
                    return buildRecipe(source, title, missing, originalRows, null, instructions);
                }
                if (kcal != null && isMainIngredient(row.ingredient)) {
                    scaledMainTotal += kcal;
                }
                scaledRows.add(new Row(row.ingredient, grams, kcal, row.originalMeasure, row.macros.scale(factor)));
            }
            return Double.isFinite(scaledMainTotal) && scaledMainTotal > 0
                    ? buildRecipe(source, title, missing, scaledRows, scaledMainTotal, instructions)
                    : buildRecipe(source, title, missing, originalRows, null, instructions);
        }

        private static Recipe buildRecipe(String source, String title, List<String> missing,
                                          List<Row> rows, Double calories, String instructions) {
            List<Row> mainRows = new ArrayList<>();
            Double totalGrams = 0.0;
            Double totalCalories = 0.0;
            Macros totalMacros = new Macros(0.0, 0.0, 0.0);

            for (Row row : rows) {
                if (!isMainIngredient(row.ingredient)) {
                    continue;
                }
                mainRows.add(row);
                totalGrams = addKnownAmount(totalGrams, row.grams);
                totalCalories = addKnownAmount(totalCalories, row.calories);
                totalMacros = totalMacros.plus(row.macros);
            }

            MainIngredients mainIngredients = mainRows.isEmpty()
                    ? new MainIngredients(mainRows, null, null, Macros.UNKNOWN)
                    : new MainIngredients(mainRows, totalGrams, totalCalories, totalMacros);

            return new Recipe(source, title, missing, rows, calories, instructions, mainIngredients);
        }

        private static Double addKnownAmount(Double total, Double amount) {
            if (total == null || amount == null || amount < 0) {
                return null;
            }
            double sum = total + amount;
            return Double.isFinite(sum) ? sum : null;
        }

        private Map<String, Estimate> estimateRecipePortions(List<String> lines)
                throws InterruptedException {
            if (portionGateway != null && !lines.isEmpty()) {
                try {
                    return portionGateway.estimatePortions(lines);
                } catch (IOException exception) {
                    LOGGER.log(Level.FINE, "Recipe portion lookup failed", exception);
                }
            }
            return Map.of();
        }

        private static String recipeLine(MeasuredIngredient ingredient) {
            String measure = normalizeMeasure(ingredient.measure);
            if (measure.toLowerCase(Locale.ROOT).endsWith(" " + ingredient.name.toLowerCase(Locale.ROOT))) {
                return measure;
            }
            return (measure + " " + ingredient.name).strip();
        }

        private static boolean isMainIngredient(String name) {
            String key = IngredientNames.ingredientKey(name);
            Set<String> seasonings = Set.of(
                    "salt", "pepper", "black pepper", "sugar", "honey",
                    "mint", "fresh mint", "lime", "lime juice", "sake"
            );
            return !seasonings.contains(key)
                    && !key.endsWith(" oil")
                    && !key.endsWith(" sauce")
                    && !key.endsWith(" vinegar");
        }

        private static Double caloriesForPortion(MeasuredIngredient ingredient, Double grams) {
            if (ingredient.food == null || grams == null) {
                return ingredient.recipeCalories;
            }
            return ingredient.food.getNutritionPer100g().getCalories() * (grams / 100.0);
        }

        private static Macros macrosForPortion(MeasuredIngredient ingredient, Double grams) {
            if (ingredient.food == null || grams == null) {
                return ingredient.recipeMacros;
            }
            NutritionTotals nutrition = ingredient.food.getNutritionPer100g();
            return new Macros(nutrition.getProtein(), nutrition.getCarbs(), nutrition.getFat()).scale(grams / 100.0);
        }

        private static final Pattern MEASURE = Pattern.compile(
                "^(?:(?:(\\d+)\\s+)?(\\d+)\\s*/\\s*(\\d+)|(\\d+(?:\\.\\d+)?))"
                        + "\\s*([a-z]+(?:\\s+[a-z]+)*)?$",
                Pattern.CASE_INSENSITIVE);

        private double gramsForMeasure(MeasuredIngredient ingredient) throws InterruptedException {
            String measure = normalizeMeasure(ingredient.measure);
            String suffix = " " + ingredient.name.toLowerCase(Locale.ROOT);
            if (measure.toLowerCase(Locale.ROOT).endsWith(suffix)) {
                measure = measure.substring(0, measure.length() - suffix.length()).strip();
            }
            Matcher match = MEASURE.matcher(measure);
            if (!match.matches()) {
                return Double.NaN;
            }

            double amount;
            if (match.group(4) != null) {
                amount = Double.parseDouble(match.group(4));
            } else {
                double denominator = Double.parseDouble(match.group(3));
                if (denominator == 0) {
                    return Double.NaN;
                }

                double whole = match.group(1) == null ? 0 : Double.parseDouble(match.group(1));
                amount = whole + Double.parseDouble(match.group(2)) / denominator;
            }

            if (!Double.isFinite(amount) || amount <= 0) {
                return Double.NaN;
            }

            String unit = match.group(5) == null
                    ? "piece" : match.group(5).toLowerCase(Locale.ROOT);
            double grams = massGrams(amount + " " + unit);
            if (Double.isFinite(grams)) {
                return grams;
            }

            if (unit.equals("piece")) {
                Double gramsPerPiece = Map.of(
                        "avocado", 136.0,
                        "cucumber", 301.0
                ).get(IngredientNames.ingredientKey(ingredient.name));

                if (gramsPerPiece != null) {
                    return amount * gramsPerPiece;
                }
            }

            if (unit.equals("tablespoon") || unit.equals("tablespoons") || unit.equals("tbsp")) {
                Double gramsPerSpoon = Map.of(
                        "olive oil", 13.5,
                        "soy sauce", 16.0,
                        "sake", 14.55,
                        "sesame seed", 9.0,
                        "sesame seeds", 9.0
                ).get(IngredientNames.ingredientKey(ingredient.name));

                if (gramsPerSpoon != null) {
                    return amount * gramsPerSpoon;
                }
            }

            if (portionGateway == null) {
                return Double.NaN;
            }

            try {
                return portionGateway.toGrams(ingredient.name, amount, unit);
            } catch (IOException exception) {
                LOGGER.log(Level.FINE, "Weight conversion failed for " + ingredient.name, exception);
                return Double.NaN;
            }
        }

        private static String normalizeMeasure(String measure) {
            return measure
                    .replace('\u00A0', ' ')
                    .replace('\u202F', ' ')
                    .replaceAll("(\\d)(?=[¼½¾⅓⅔⅛⅜⅝⅞])", "$1 ")
                    .replace("¼", "1/4")
                    .replace("½", "1/2")
                    .replace("¾", "3/4")
                    .replace("⅓", "1/3")
                    .replace("⅔", "2/3")
                    .replace("⅛", "1/8")
                    .replace("⅜", "3/8")
                    .replace("⅝", "5/8")
                    .replace("⅞", "7/8")
                    .replace('\u2044', '/')
                    .strip();
        }

        private static double massGrams(String measure) {
            Matcher match = MASS.matcher(measure);
            if (!match.matches()) {
                return Double.NaN;
            }
            double amount = Double.parseDouble(match.group(1));
            String unit = match.group(2).toLowerCase(Locale.ROOT);
            if (unit.startsWith("k")) {
                return amount * 1000;
            }
            if (unit.equals("oz") || unit.startsWith("ounce")) {
                return amount * 28.349523125;
            }
            if (unit.startsWith("lb") || unit.startsWith("pound")) {
                return amount * 453.59237;
            }
            return amount;
        }

        static final class MeasuredIngredient {
            final String name;
            final String measure;
            final FoodItem food;
            final Double recipeCalories;
            final Macros recipeMacros;

            MeasuredIngredient(SearchRecipeDataAccessInterface.Ingredient ingredient, FoodItem food) {
                this.name = ingredient.name;
                this.measure = ingredient.measure;
                this.food = food;
                this.recipeCalories = ingredient.calories;
                this.recipeMacros = ingredient.macros;
            }
        }
    }
}
