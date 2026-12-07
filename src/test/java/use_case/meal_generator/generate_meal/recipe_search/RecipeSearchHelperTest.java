package use_case.meal_generator.generate_meal.recipe_search;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import entity.FoodItem;
import entity.NutritionTotals;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.spi.ToolProvider;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;
import use_case.meal_generator.generate_meal.recipe_search.RecipeSearchDataAccessInterface.Macros;
import use_case.meal_generator.generate_meal.recipe_search.RecipeSearchDataAccessInterface.PortionDataAccess;

/** Verifies recipe matching, scaling, and fallback behavior with stub providers. */
class RecipeSearchHelperTest {
    @Test
    void compiledMealGeneratorUseCasesOnlyDependInward() throws Exception {
        Path classes = Path.of(RecipeSearchHelper.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        var analyzer = ToolProvider.findFirst("jdeps").orElseThrow();
        StringWriter report = new StringWriter();
        PrintWriter output = new PrintWriter(report);
        String useCases = "use_case.meal_generator.";
        int exitCode = analyzer.run(output, output, "-verbose:class", "-filter:none", "-include",
                "use_case[.]meal_generator[.].*", classes.toString());
        assertEquals(0, exitCode, report::toString);

        List<String[]> dependencies = report.toString().lines().map(String::strip)
                .filter(line -> line.startsWith(useCases) && line.contains(" -> "))
                .map(line -> line.split("\\s+"))
                .collect(Collectors.toList());
        String generation = useCases + "generate_meal.";
        String saving = useCases + "save_generated_dish.";
        String recipeSearch = generation + "recipe_search.";
        assertTrue(dependencies.stream().anyMatch(edge ->
                edge[0].equals(generation + "GenerateMealInteractor")
                        && edge[2].equals(recipeSearch + "RecipeSearchInterface")), report::toString);
        assertTrue(dependencies.stream().anyMatch(edge ->
                edge[0].equals(recipeSearch + "RecipeSearchHelper")
                        && edge[2].equals(recipeSearch + "RecipeSearchInterface")), report::toString);

        List<String> violations = dependencies.stream()
                .filter(edge -> !isAllowedDependency(edge[0], edge[2], generation, saving))
                .map(edge -> edge[0] + " -> " + edge[2])
                .collect(Collectors.toList());
        assertEquals(List.of(), violations);
    }

    private static boolean isAllowedDependency(String source, String target, String generation, String saving) {
        if (source.startsWith(generation) && target.startsWith(generation)) {
            return !target.startsWith(generation + "recipe_search.RecipeSearchHelper")
                    || source.startsWith(generation + "recipe_search.");
        }
        return source.startsWith(saving) && target.startsWith(saving)
                || target.startsWith("entity.")
                || target.startsWith("java.") && !target.startsWith("java.awt.");
    }

    @Test
    void usesRecipeCaloriesForUnselectedMainIngredientAndScalesTheWholeMeal() throws Exception {
        RecipeSearchDataAccessInterface source = gateway("Spoonacular", terms ->
                List.of(new RecipeSearchDataAccessInterface.Match("123", "Salmon and Avocado", 1, List.of("Avocado"),
                        List.of(new RecipeSearchDataAccessInterface.Ingredient("Salmon", "100 g", null),
                                new RecipeSearchDataAccessInterface.Ingredient(
                                        "Avocado", "50 g", 50.0, new Macros(1.0, 4.0, null))))));
        RecipeSearchHelper search = new RecipeSearchHelper(List.of(source), null);
        RecipeSearchOutputData result = successfulSearch(search, List.of(salmon()), 500);
        assertEquals(500, result.calories, 0.0001);
        assertEquals(500, result.rows.stream().mapToDouble(row -> row.calories).sum(), 0.0001);
        assertEquals(400, result.rows.get(0).calories, 0.0001);
        assertEquals(100, result.rows.get(1).calories, 0.0001);
        assertEquals(100, result.rows.get(1).grams, 0.0001);
        assertEquals(40.0, result.rows.get(0).macros.protein);
        assertEquals(0.0, result.rows.get(0).macros.carbs);
        assertEquals(20.0, result.rows.get(0).macros.fat);
        assertEquals(2.0, result.rows.get(1).macros.protein);
        assertEquals(8.0, result.rows.get(1).macros.carbs);
        assertNull(result.rows.get(1).macros.fat);
        assertEquals(List.of("Avocado"), result.missingIngredientNames);
    }

    @Test
    void reportsNoMatchesWhenProviderReturnsAnEmptyList() throws Exception {
        var request = new RecipeSearchInputData(List.of(salmon()), 200);
        IOException failure = assertThrows(IOException.class, () -> service(terms -> List.of()).search(request));

        assertTrue(failure.getMessage().contains("No recipes found"));
    }

    @Test
    void returnsAtMostThreeRecipesWithScaledCandidatesFirst() throws Exception {
        RecipeSearchDataAccessInterface.Ingredient scaled =
                new RecipeSearchDataAccessInterface.Ingredient("Salmon", "100 g", null);
        RecipeSearchDataAccessInterface.Ingredient original =
                new RecipeSearchDataAccessInterface.Ingredient("Salmon", "", null);
        RecipeSearchHelper search = service(terms -> List.of(
                new RecipeSearchDataAccessInterface.Match("1", "First original", 1, List.of(),
                        List.of(original), "First original steps"),
                new RecipeSearchDataAccessInterface.Match("2", "First scaled", 1, List.of(),
                        List.of(scaled), "First scaled steps"),
                new RecipeSearchDataAccessInterface.Match("3", "Second scaled", 1, List.of(),
                        List.of(scaled), "Second scaled steps"),
                new RecipeSearchDataAccessInterface.Match("4", "Second original", 1, List.of(),
                        List.of(original), "Second original steps")));

        RecipeSearchOutputData output = successfulSearch(search, List.of(salmon()), 200);

        assertEquals(List.of("First scaled", "Second scaled", "First original"),
                output.recipes.stream().map(recipe -> recipe.title).collect(Collectors.toList()));
        assertEquals("Second scaled steps", output.recipes.get(1).instructions);
        assertNull(output.recipes.get(2).calories);
    }

    @Test
    void keepsOriginalRecipeWhenNutritionIsUnavailable() throws Exception {
        RecipeSearchHelper search = service(terms ->
                List.of(recipe(new RecipeSearchDataAccessInterface.Ingredient("Avocado", "50 g", null))));

        RecipeSearchOutputData result = successfulSearch(search, List.of(salmon()), 500);

        assertNull(result.calories);
        assertEquals("50 g", result.rows.get(1).originalMeasure);
        assertEquals(40.0, result.rows.get(0).macros.protein);
        assertNull(result.rows.get(1).macros.protein);
    }

    @Test
    void scalesWithAnEstimateFromTheSeparatePortionGateway() throws Exception {
        RecipeSearchDataAccessInterface source = gateway("Recipe provider", terms ->
                List.of(recipe(new RecipeSearchDataAccessInterface.Ingredient("Avocado", "50 g", null))));
        PortionDataAccess portions = new PortionDataAccess() {
            @Override
            public double toGrams(String name, double amount, String unit) {
                throw new AssertionError("Gram measures require no external conversion");
            }

            @Override
            public Map<String, Estimate> estimatePortions(List<String> ingredientLines) {
                assertEquals(List.of("50 g Avocado"), ingredientLines);
                return Map.of("50 g Avocado", new Estimate(50, 100.0, new Macros(2.0, 6.0, 8.0)));
            }
        };

        RecipeSearchOutputData result = successfulSearch(
                new RecipeSearchHelper(List.of(source), portions), List.of(salmon()), 250);

        assertEquals(250, result.calories, 0.0001);
        assertEquals(25, result.rows.get(1).grams, 0.0001);
        assertEquals(50, result.rows.get(1).calories, 0.0001);
        assertEquals(1.0, result.rows.get(1).macros.protein);
        assertEquals(3.0, result.rows.get(1).macros.carbs);
        assertEquals(4.0, result.rows.get(1).macros.fat);
    }

    @Test
    void usesWeightConversionForPieceAmountsOnlyWhenAvailable() throws Exception {
        RecipeSearchDataAccessInterface source = gateway("Recipe provider", terms -> List.of(
                new RecipeSearchDataAccessInterface.Match("123", "Salmon fillets", 1, List.of(),
                        List.of(new RecipeSearchDataAccessInterface.Ingredient("Salmon", "2", null)))));
        RecipeSearchOutputData withoutWeight = successfulSearch(
                new RecipeSearchHelper(List.of(source), null), List.of(salmon()), 300);
        assertEquals("2", withoutWeight.rows.get(0).originalMeasure);
        assertNull(withoutWeight.rows.get(0).macros.protein);

        PortionDataAccess portions = new PortionDataAccess() {
            @Override
            public double toGrams(String name, double amount, String unit) {
                assertEquals("Salmon", name);
                assertEquals(2.0, amount);
                assertEquals("piece", unit);
                return 240;
            }

            @Override
            public Map<String, Estimate> estimatePortions(List<String> ingredientLines) {
                throw new AssertionError("Known weight and Food Bank nutrition need no second lookup");
            }
        };
        RecipeSearchOutputData withWeight = successfulSearch(
                new RecipeSearchHelper(List.of(source), portions), List.of(salmon()), 300);
        assertEquals(150.0, withWeight.rows.get(0).grams);
        assertEquals(30.0, withWeight.rows.get(0).macros.protein);
        assertEquals(0.0, withWeight.rows.get(0).macros.carbs);
        assertEquals(15.0, withWeight.rows.get(0).macros.fat);
    }

    @Test
    void prefersIngredientSpecificProviderConversionAndFallsBackToLocalReferences() throws Exception {
        FoodItem egg = new FoodItem("egg", "Whole Egg", new NutritionTotals(143, 13, 1, 10));
        FoodItem oil = new FoodItem("oil", "Olive Oil", new NutritionTotals(884, 0, 0, 100));
        RecipeSearchDataAccessInterface source = gateway("Recipe provider", terms -> List.of(recipe(
                new RecipeSearchDataAccessInterface.Ingredient("Egg", "1 large, beaten", null),
                new RecipeSearchDataAccessInterface.Ingredient("Olive Oil", "½ tbsp", null))));
        List<String> conversions = new ArrayList<>();
        PortionDataAccess portions = new PortionDataAccess() {
            @Override
            public double toGrams(String name, double amount, String unit) throws IOException {
                conversions.add(name + " " + amount + " " + unit);
                if (name.equals("Egg")) {
                    return 52;
                }
                throw new IOException("Volume conversion unavailable");
            }

            @Override
            public Map<String, Estimate> estimatePortions(List<String> ingredientLines) {
                throw new AssertionError("All weights and references were resolved");
            }
        };

        RecipeSearchOutputData.Recipe selected = successfulSearch(
                new RecipeSearchHelper(List.of(source), portions), List.of(salmon(), egg, oil), 400).recipes.get(0);
        assertEquals(List.of("Egg 1.0 large", "Olive Oil 0.5 tablespoon"), conversions);
        assertEquals(RecipeNutrition.WeightSource.DIRECT, selected.nutrition.ingredients.get(0).weightSource);
        assertEquals(RecipeNutrition.WeightSource.PROVIDER_ESTIMATE, selected.nutrition.ingredients.get(1).weightSource);
        assertEquals(RecipeNutrition.WeightSource.LOCAL_ESTIMATE, selected.nutrition.ingredients.get(2).weightSource);
        assertEquals(52.0, selected.original.rows.get(1).grams);
        assertEquals(2, selected.original.rows.size());
        assertEquals(6.75, selected.nutrition.ingredients.get(2).grams);
        assertEquals(400.0, selected.calories, 1e-9);
        assertEquals(52 / 6.75, selected.rows.get(1).grams / selected.rows.get(2).grams, 1e-9);
    }

    @Test
    void searchesWithTheBaseNameAndKeepsUserNutritionForTheMatchingFood() throws Exception {
        FoodItem canned = new FoodItem("canned", "Beef, cured, corned beef, canned",
                new NutritionTotals(250, 10, 0, 10));
        RecipeSearchHelper search = service(terms -> {
            assertEquals(List.of("beef"), terms);
            return List.of(new RecipeSearchDataAccessInterface.Match("1", "Beef recipe", 1, List.of(),
                    List.of(new RecipeSearchDataAccessInterface.Ingredient("Beef", "100 g", 100.0))));
        });

        RecipeSearchOutputData result = successfulSearch(search, List.of(canned), 500);

        assertEquals(200, result.rows.get(0).grams, 0.001);
        assertTrue(result.missingIngredientNames.isEmpty());
    }

    @Test
    void doesNotUseBeefNutritionForStock() throws Exception {
        FoodItem canned = new FoodItem("canned", "Beef, cured, corned beef, canned",
                new NutritionTotals(250, 10, 0, 10));
        RecipeSearchHelper search = service(terms ->
                List.of(new RecipeSearchDataAccessInterface.Match("1", "Stock recipe", 1, List.of(),
                        List.of(new RecipeSearchDataAccessInterface.Ingredient("Beef Stock", "100 g", null)))));

        RecipeSearchOutputData result = successfulSearch(search, List.of(canned), 500);

        assertNull(result.calories);
        assertEquals(List.of("Beef Stock"), result.missingIngredientNames);
    }

    @Test
    void usesAvailableProviderWhenAnotherProviderFails() throws Exception {
        RecipeSearchInterface service = new RecipeSearchHelper(List.of(unavailableGateway(),
                gateway("Available provider", terms -> List.of(recipe()))), null);

        RecipeSearchOutputData result = successfulSearch(service, List.of(salmon()), 200);

        assertEquals("Available provider", result.source);
        assertEquals(200.0, result.calories);
    }

    @Test
    void reportsSearchFailureWhenNoProviderIsAvailable() throws Exception {
        RecipeSearchInterface service = new RecipeSearchHelper(List.of(unavailableGateway()), null);

        var request = new RecipeSearchInputData(List.of(salmon()), 200);
        IOException failure = assertThrows(IOException.class, () -> service.search(request));

        assertTrue(failure.getMessage().contains("No recipes found"));
        assertTrue(failure.getMessage().contains("Unavailable provider search failed"));
    }

    private static RecipeSearchOutputData successfulSearch(
            RecipeSearchInterface search, List<FoodItem> foods, double target)
            throws IOException, InterruptedException {
        return search.search(new RecipeSearchInputData(foods, target));
    }

    private static RecipeSearchDataAccessInterface unavailableGateway() {
        return new RecipeSearchDataAccessInterface() {
            @Override
            public String source() {
                return "Unavailable provider";
            }

            @Override
            public List<Match> findRecipes(List<String> terms) throws IOException {
                throw new IOException("HTTP 503");
            }
        };
    }

    private static RecipeSearchHelper service(
            Function<List<String>, List<RecipeSearchDataAccessInterface.Match>> find) {
        return new RecipeSearchHelper(List.of(gateway("TheMealDB", find)), null);
    }

    private static RecipeSearchDataAccessInterface gateway(
            String source, Function<List<String>, List<RecipeSearchDataAccessInterface.Match>> find) {
        return new RecipeSearchDataAccessInterface() {
            @Override
            public String source() {
                return source;
            }

            @Override
            public List<Match> findRecipes(List<String> terms) {
                return find.apply(terms);
            }
        };
    }

    private static FoodItem salmon() {
        return new FoodItem("salmon", "Salmon", new NutritionTotals(200, 20, 0, 10));
    }

    private static RecipeSearchDataAccessInterface.Match recipe(RecipeSearchDataAccessInterface.Ingredient... extras) {
        List<RecipeSearchDataAccessInterface.Ingredient> ingredients = new ArrayList<>();
        ingredients.add(new RecipeSearchDataAccessInterface.Ingredient("Salmon", "200 g", null));
        ingredients.addAll(List.of(extras));
        return new RecipeSearchDataAccessInterface.Match("123", "Grilled Salmon", 1, List.of(), ingredients);
    }
}
