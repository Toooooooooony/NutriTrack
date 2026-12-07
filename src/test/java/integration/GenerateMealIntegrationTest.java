package integration;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import app.AppBuilder;
import data_access.GenerateMealDataAccessAdapter;
import data_access.InMemoryFoodDataAccessObject;
import data_access.InMemoryMealPlanDataAccessObject;
import data_access.JsonFoodDataAccessObject;
import data_access.JsonUserHistoryDataAccessObject;
import data_access.SaveGeneratedDishDataAccessAdapter;
import entity.DailyMealPlan;
import entity.FoodItem;
import entity.FoodPortion;
import entity.MealSchedule;
import entity.MealSlot;
import entity.NutritionTotals;
import entity.PlannedMeal;
import interface_adapter.generate_meal.GenerateMealController;
import interface_adapter.generate_meal.GenerateMealPresenter;
import interface_adapter.generate_meal.GenerateMealViewModel.MealSlotChoices;
import interface_adapter.generate_meal.GenerateMealViewModel.SaveResult;
import interface_adapter.generate_meal.GenerateMealViewModel;
import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.awt.GraphicsEnvironment;
import java.awt.Rectangle;
import java.awt.Window;
import java.awt.event.ActionEvent;
import java.awt.event.MouseEvent;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Function;
import java.util.function.Predicate;
import javax.swing.CellRendererPane;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JToggleButton;
import javax.swing.JComboBox;
import javax.swing.JComponent;
import javax.swing.JDialog;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.KeyStroke;
import javax.swing.SwingUtilities;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import use_case.edit_meal.PlannedMealDataAccessException;
import use_case.food_bank.FoodBankLookup;
import use_case.meal_generator.generate_meal.GenerateMealInputBoundary;
import use_case.meal_generator.generate_meal.GenerateMealInputData;
import use_case.meal_generator.generate_meal.GenerateMealInteractor;
import use_case.meal_generator.generate_meal.GenerateMealOutputData.IngredientChoices;
import use_case.meal_generator.generate_meal.GenerateMealOutputData.Option;
import use_case.meal_generator.generate_meal.recipe_search.RecipeSearchDataAccessInterface.IngredientNutrition;
import use_case.meal_generator.generate_meal.recipe_search.RecipeSearchDataAccessInterface.Macros;
import use_case.meal_generator.generate_meal.recipe_search.RecipeSearchDataAccessInterface;
import use_case.meal_generator.generate_meal.recipe_search.RecipeSearchHelper;
import use_case.meal_generator.generate_meal.recipe_search.RecipeSearchInterface;
import use_case.meal_generator.generate_meal.recipe_search.RecipeSearchOutputData;
import use_case.meal_generator.save_generated_dish.SaveGeneratedDishInteractor;
import view.AddPlannedMealView;
import view.CreatePlanView;
import view.GenerateMealView;
import view.food_bank.FoodBankView;

/**
 * Verifies that Meal Generator uses saved Food Bank items to generate
 * recipe portions that can be added to an existing meal plan.
 *
 * <p>The tests cover portion scaling, missing ingredient warnings,
 * and fallback to original portions when nutrition data is incomplete.
 * They also verify that successful and failed search results are
 * published on the Swing event dispatch thread.
 */
class GenerateMealIntegrationTest {
    private final GenerateMealViewModel viewModel = new GenerateMealViewModel();

    @Test
    void filtersIngredientNamesAsTextChanges() throws Exception {
        InMemoryFoodDataAccessObject repository = new InMemoryFoodDataAccessObject();
        repository.addFood(salmon());
        repository.addFood(new FoodItem("salt", "Sea Salt", new NutritionTotals(0, 0, 0, 0)));
        SwingUtilities.invokeAndWait(() -> {
            GenerateMealView view = new AppBuilder(repository).buildGenerateMealView(
                    request -> recipeResult("Fresh recipe"));
            JTextField search = field(view, "Search ingredients");
            JList<?> results = ingredientResults(view);

            assertFalse(isVisibleInView(results));
            assertLabel(view, "0 selected");
            search.setText("SaL");
            assertTrue(isVisibleInView(results));
            assertEquals(List.of("Salmon", "Sea Salt"), resultNames(results));
            assertNull(findIfPresent(view, JLabel.class, label -> label.getText().startsWith("Salmon (")));

            search.setText("aLm");
            assertEquals(List.of("Salmon"), resultNames(results));
            search.setText("200");
            assertTrue(resultNames(results).isEmpty());
            assertTrue(isVisibleInView(find(view, JLabel.class,
                    label -> label.getText().equals("No ingredients match your search."))));
            search.setText("");
            assertFalse(isVisibleInView(results));
            assertFalse(isVisibleInView(find(view, JLabel.class,
                    label -> label.getText().equals("No ingredients match your search."))));
        });
    }

    @Test
    void navigatesResultsAndDismissesSearchWithKeyboard() throws Exception {
        InMemoryFoodDataAccessObject repository = new InMemoryFoodDataAccessObject();
        repository.addFood(salmon());
        repository.addFood(new FoodItem("salt", "Sea Salt", new NutritionTotals(0, 0, 0, 0)));
        SwingUtilities.invokeAndWait(() -> {
            GenerateMealView view = new AppBuilder(repository).buildGenerateMealView(
                    request -> recipeResult("Fresh recipe"));
            JTextField search = field(view, "Search ingredients");
            JList<?> results = ingredientResults(view);
            search.setText("sal");
            assertEquals(0, results.getSelectedIndex());
            pressSearchKey(search, "DOWN");
            assertEquals(1, results.getSelectedIndex());
            pressSearchKey(search, "UP");
            assertEquals(0, results.getSelectedIndex());
            pressSearchKey(search, "ESCAPE");
            assertFalse(isVisibleInView(results));
            assertEquals("sal", search.getText());
            search.postActionEvent();
            assertLabel(view, "0 selected");

            pressSearchKey(search, "DOWN");
            pressSearchKey(search, "DOWN");
            search.postActionEvent();
            assertLabel(view, "Sea Salt (0 kcal/100 g)");
            assertLabel(view, "1 selected");
            assertEquals("", search.getText());
            assertFalse(isVisibleInView(results));
        });
    }

    @Test
    void submitsUniqueSelectedIdsAndSupportsRemovalAndClearAll() throws Exception {
        GenerateMealPresenter presenter = new GenerateMealPresenter(viewModel, Runnable::run);
        AtomicInteger catalogLoads = new AtomicInteger();
        AtomicReference<GenerateMealInputData> submitted = new AtomicReference<>();
        GenerateMealInputBoundary useCase = new GenerateMealInputBoundary() {
            @Override
            public void loadIngredients() {
                catalogLoads.incrementAndGet();
                presenter.prepareIngredientChoices(new IngredientChoices(List.of(
                        new Option("rice-1", "Rice", 130),
                        new Option("beans-3", "Black Beans", 132),
                        new Option("rice-1", "Rice (duplicate ID)", 130),
                        new Option("rice-2", "Rice", 150))));
            }

            @Override
            public void correctIngredient(GenerateMealInputData.IngredientCorrection correction) {
                throw new AssertionError("The ingredient picker does not correct recipes");
            }

            @Override
            public void execute(GenerateMealInputData inputData, BooleanSupplier isCurrent) {
                submitted.set(inputData);
            }
        };
        GenerateMealView[] view = new GenerateMealView[1];
        SwingUtilities.invokeAndWait(() -> {
            view[0] = new GenerateMealView(new GenerateMealController(useCase, null), viewModel);
            JTextField search = field(view[0], "Search ingredients");
            JList<?> results = ingredientResults(view[0]);
            search.setText("rice");
            assertEquals(List.of("Rice", "Rice"), resultNames(results));
            clickResult(results, 0);
            assertEquals("", search.getText());
            assertFalse(isVisibleInView(results));
            assertLabel(view[0], "Rice (130 kcal/100 g)");
            assertLabel(view[0], "1 selected");

            search.setText("rice");
            assertEquals(List.of("Rice"), resultNames(results));
            search.postActionEvent();
            search.setText("beans");
            assertLabel(view[0], "Rice (130 kcal/100 g)");
            assertLabel(view[0], "Rice (150 kcal/100 g)");
            assertLabel(view[0], "2 selected");
            search.postActionEvent();
            assertLabel(view[0], "3 selected");

            JButton remove = find(view[0], JButton.class, button -> "Remove Rice".equals(
                    button.getAccessibleContext().getAccessibleName()));
            remove.doClick(0);
            assertNull(findIfPresent(view[0], JLabel.class, label -> label.getText().equals("Rice (130 kcal/100 g)")));
            assertLabel(view[0], "2 selected");
            search.setText("rice");
            assertEquals(List.of("Rice"), resultNames(results));
            field(view[0], "Target calories (kcal)").setText("350");
        });

        clickAndWait(view[0], "Generate meal");
        assertEquals(List.of("beans-3", "rice-2"), submitted.get().getFoodIds());
        assertEquals(350.0, submitted.get().getTargetCalories());

        SwingUtilities.invokeAndWait(() -> {
            click(view[0], "Clear All");
            assertLabel(view[0], "0 selected");
            assertFalse(find(view[0], JButton.class, button -> "Clear All".equals(button.getText())).isEnabled());
            assertNull(findIfPresent(view[0], JButton.class, button -> "Remove".equals(button.getText())));
            field(view[0], "Search ingredients").setText("beans");
            assertEquals(List.of("Black Beans"), resultNames(ingredientResults(view[0])));
        });
        assertEquals(1, catalogLoads.get());
    }

    @Test
    void refreshRetainsAnEditedFoodByIdAndRemovesItAfterDeletion() throws Exception {
        InMemoryFoodDataAccessObject repository = new InMemoryFoodDataAccessObject();
        repository.addFood(salmon());
        FoodItem edited = new FoodItem("salmon", "Wild Salmon", new NutritionTotals(245, 20, 0, 10));
        AtomicReference<FoodItem> searchedFood = new AtomicReference<>();
        GenerateMealView[] view = new GenerateMealView[1];
        SwingUtilities.invokeAndWait(() -> {
            view[0] = new AppBuilder(repository).buildGenerateMealView(request -> {
                searchedFood.set(request.getFoods().get(0));
                return recipeResult("Fresh recipe");
            });
            prepareSearch(view[0]);
            repository.updateFood(edited);
            view[0].refreshIngredients();
            assertNull(findIfPresent(view[0], JLabel.class, label -> label.getText().startsWith("Salmon (")));
            assertLabel(view[0], "Wild Salmon (245 kcal/100 g)");
            assertLabel(view[0], "1 selected");
        });

        clickAndWait(view[0], "Generate meal");
        assertSame(edited, searchedFood.get());

        SwingUtilities.invokeAndWait(() -> {
            repository.deleteFood(edited.getId());
            view[0].refreshIngredients();
            assertNull(repository.getFoodById(edited.getId()));
            assertNull(findIfPresent(view[0], JLabel.class, label -> label.getText().contains("Salmon")));
            assertLabel(view[0], "0 selected");
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void lateResultFromCancelledSearchCannotReplaceNewerOutcome(boolean newerSucceeds) throws Exception {
        CountDownLatch oldStarted = new CountDownLatch(1);
        CountDownLatch oldInterrupted = new CountDownLatch(1);
        CountDownLatch releaseOld = new CountDownLatch(1);
        CountDownLatch oldResultQueued = new CountDownLatch(1);
        AtomicReference<Thread> originalWorker = new AtomicReference<>();
        AtomicInteger requests = new AtomicInteger();
        RecipeSearchInterface search = request -> {
            assertFalse(SwingUtilities.isEventDispatchThread());
            if (requests.getAndIncrement() == 0) {
                originalWorker.set(Thread.currentThread());
                oldStarted.countDown();
                try {
                    assertTrue(releaseOld.await(5, TimeUnit.SECONDS));
                } catch (InterruptedException exception) {
                    oldInterrupted.countDown();
                    // Simulate a provider that keeps working after its caller cancels.
                    assertTrue(releaseOld.await(5, TimeUnit.SECONDS));
                }
                if (newerSucceeds) {
                    throw new IOException("Old failure");
                }
                return recipeResult("Old recipe");
            }
            if (newerSucceeds) {
                return recipeResult("New recipe");
            }
            throw new IOException("New failure");
        };
        Executor onEdt = task -> {
            if (SwingUtilities.isEventDispatchThread()) {
                task.run();
            } else {
                SwingUtilities.invokeLater(task);
                if (Thread.currentThread() == originalWorker.get()) {
                    oldResultQueued.countDown();
                }
            }
        };
        GenerateMealView[] view = new GenerateMealView[1];
        JPanel host = new JPanel();
        try {
            SwingUtilities.invokeAndWait(() -> {
                view[0] = new GenerateMealView(controllerWith(search, onEdt), viewModel);
                prepareSearch(view[0]);
                host.add(view[0]);
                host.addNotify();
                click(view[0], "Generate meal");
            });
            assertTrue(oldStarted.await(5, TimeUnit.SECONDS));
            SwingUtilities.invokeAndWait(() -> {
                host.remove(view[0]);
                assertLabel(view[0], "Recipe search cancelled.");
                host.add(view[0]);
            });
            assertTrue(oldInterrupted.await(5, TimeUnit.SECONDS), "Disposing the view must interrupt the old worker");
            clickAndWait(view[0], "Generate meal");

            releaseOld.countDown();
            assertTrue(oldResultQueued.await(5, TimeUnit.SECONDS));
            SwingUtilities.invokeAndWait(() -> {
                if (newerSucceeds) {
                    assertEquals("New recipe (Test source)", viewModel.getRecipeTitle());
                    assertEquals("", viewModel.getSearchMessage());
                } else {
                    assertTrue(viewModel.getRecipes().isEmpty());
                    assertTrue(viewModel.getSearchMessage().contains("No recipe could be loaded"));
                }
                assertTrue(find(view[0], JButton.class, button -> button.getText().equals("Generate meal")).isEnabled());
            });
        } finally {
            releaseOld.countDown();
            SwingUtilities.invokeAndWait(host::removeNotify);
        }
    }

    @Test
    void resolvesPersistedIngredientsThroughTheSharedLookup(@TempDir Path directory) throws Exception {
        Path file = directory.resolve("foods.json");
        new JsonFoodDataAccessObject(file).addFood(salmon());
        FoodBankLookup lookup = new JsonFoodDataAccessObject(file);
        assertNull(lookup.getFoodById("missing"));
        RecipeSearchInterface search = request -> {
            assertEquals("salmon", request.getFoods().get(0).getId());
            return recipeResult("Persisted recipe");
        };
        GenerateMealPresenter presenter = new GenerateMealPresenter(viewModel, SwingUtilities::invokeLater);
        var plans = new InMemoryMealPlanDataAccessObject(new InMemoryFoodDataAccessObject());
        GenerateMealController controller = new GenerateMealController(
                new GenerateMealInteractor(new GenerateMealDataAccessAdapter(lookup), presenter, search),
                new SaveGeneratedDishInteractor(new SaveGeneratedDishDataAccessAdapter(plans), presenter));
        searchAndWait(controller, 200);

        assertEquals("Persisted recipe (Test source)", viewModel.getRecipeTitle());
    }

    @Test
    void usesExternalNutritionAndLeavesFoodBankUnchanged(@TempDir Path directory) throws Exception {
        double targetCalories = 501.23456;
        double scale = targetCalories / 537.15;
        LocalDate date = LocalDate.now().plusDays(1);
        Path foodFile = directory.resolve("foods.json");
        JsonFoodDataAccessObject foodBank = new JsonFoodDataAccessObject(foodFile);
        foodBank.addFood(salmon());
        foodBank.addFood(new FoodItem("avocado", "Avocado, raw", new NutritionTotals(160, 2, 8.8, 15)));
        byte[] originalFoods = Files.readAllBytes(foodFile);
        AtomicBoolean failNextPlanWrite = new AtomicBoolean(true);
        InMemoryMealPlanDataAccessObject plans = new InMemoryMealPlanDataAccessObject(foodBank) {
            @Override
            public synchronized void saveUpdatedPlan(DailyMealPlan plan) throws PlannedMealDataAccessException {
                if (failNextPlanWrite.getAndSet(false)) {
                    throw new PlannedMealDataAccessException("Simulated plan write failure.");
                }
                super.saveUpdatedPlan(plan);
            }
        };

        PlannedMeal dinner = new PlannedMeal("dinner-meal", "dinner");
        dinner.addPortion(FoodPortion.from(salmon(), 50));
        DailyMealPlan original = new DailyMealPlan("plan", date, List.of(dinner));
        plans.save(original, new MealSchedule(List.of(new MealSlot("dinner", "Dinner"))));

        RecipeSearchDataAccessInterface recipes = gateway("TheMealDB", terms -> List.of(
                new RecipeSearchDataAccessInterface.Match(
                        "salad", "Salmon Avocado Salad", 1, List.of("Avocado"),
                        List.of(
                                new RecipeSearchDataAccessInterface.Ingredient("Salmon", "120 g", null),
                                new RecipeSearchDataAccessInterface.Ingredient("Avocado", "100 g", null),
                                new RecipeSearchDataAccessInterface.Ingredient("Cucumber", "1", null),
                                new RecipeSearchDataAccessInterface.Ingredient("Spinach", "400 g", 92.0),
                                new RecipeSearchDataAccessInterface.Ingredient("Olive Oil", "3 tbsp", null)))));
        List<String> queries = new ArrayList<>();
        RecipeSearchHelper search = new RecipeSearchHelper(List.of(recipes), null, name -> {
            queries.add(name);
            if (name.equals("Cucumber")) {
                return List.of(
                        new IngredientNutrition("Cucumber salad", 80, new Macros(5.0, 4.0, 2.0)),
                        new IngredientNutrition("Cucumber, with peel, raw", 15, new Macros(0.7, 3.6, 0.1)));
            }
            if (name.equals("Olive Oil")) {
                return List.of(new IngredientNutrition("Oil, olive, salad or cooking", 884, new Macros(0.0, 0.0, 100.0)));
            }
            return List.of(new IngredientNutrition("Spinach, raw", 23, new Macros(2.9, 3.6, 0.4)));
        });
        GenerateMealPresenter presenter = new GenerateMealPresenter(viewModel, SwingUtilities::invokeLater);
        GenerateMealController controller = new GenerateMealController(
                new GenerateMealInteractor(new GenerateMealDataAccessAdapter(foodBank), presenter, search),
                new SaveGeneratedDishInteractor(new SaveGeneratedDishDataAccessAdapter(plans), presenter));

        AtomicReference<MealSlotChoices> mealSlots = new AtomicReference<>();
        AtomicReference<SaveResult> saveResult = new AtomicReference<>();
        viewModel.addMealSlotChoicesListener(event -> mealSlots.set((MealSlotChoices) event.getNewValue()));
        viewModel.addSaveResultListener(event -> saveResult.set((SaveResult) event.getNewValue()));

        searchAndWait(controller, targetCalories);
        GenerateMealViewModel.Recipe selected = viewModel.getRecipes().get(0);
        assertEquals("", selected.saveUnavailableReason);
        assertEquals(List.of("Cucumber", "Spinach", "Olive Oil"), queries);
        assertTrue(selected.canSave());
        assertEquals("", selected.missingIngredients);
        assertArrayEquals(originalFoods, Files.readAllBytes(foodFile));
        assertSame(original, plans.findPlanByDate(date));

        controller.saveDish(date, "missing-slot", selected);
        SwingUtilities.invokeAndWait(() -> { });
        assertFalse(saveResult.get().success);
        assertArrayEquals(originalFoods, Files.readAllBytes(foodFile));
        assertSame(original, plans.findPlanByDate(date));

        controller.loadMealSlots(date);
        SwingUtilities.invokeAndWait(() -> { });
        assertEquals(date, mealSlots.get().date);
        assertEquals(1, mealSlots.get().options.size());
        assertEquals("Dinner", mealSlots.get().options.get(0).name);

        controller.saveDish(date, mealSlots.get().options.get(0).id, selected);
        SwingUtilities.invokeAndWait(() -> { });
        assertFalse(saveResult.get().success);
        assertEquals("Could not save the dish.", saveResult.get().message);
        assertSame(original, plans.findPlanByDate(date));
        assertArrayEquals(originalFoods, Files.readAllBytes(foodFile));

        controller.saveDish(date, mealSlots.get().options.get(0).id, selected);
        SwingUtilities.invokeAndWait(() -> { });
        assertTrue(saveResult.get().success);

        DailyMealPlan saved = plans.findPlanByDate(date);
        List<FoodPortion> portions = saved.getMealBySlotId("dinner").getPortions();
        assertEquals(1, dinner.getPortions().size());
        assertEquals(2, portions.size());
        assertEquals("Salmon", portions.get(0).getFoodName());
        assertEquals("Salmon Avocado Salad", portions.get(1).getFoodName());
        assertEquals(921.0 * scale, portions.get(1).getQuantityGrams(), 1e-9);
        NutritionTotals nutrition = portions.get(1).getNutrition();
        assertEquals(targetCalories, nutrition.getCalories(), 1e-9);
        assertEquals(39.707 * scale, nutrition.getProtein(), 1e-9);
        assertEquals(34.036 * scale, nutrition.getCarbs(), 1e-9);
        assertEquals(28.901 * scale, nutrition.getFat(), 1e-9);
        assertEquals(100.0 + targetCalories,
                saved.getMealBySlotId("dinner").getTotalNutrition().getCalories(), 1e-9);

        assertTrue(portions.get(1).getFoodId().startsWith("dish-"));
        assertArrayEquals(originalFoods, Files.readAllBytes(foodFile));
        assertEquals(2, new JsonFoodDataAccessObject(foodFile).getAllFoods().size());
        assertSame(selected, viewModel.getRecipes().get(0));
    }

    @Test
    void cancellingSaveDialogLeavesBothJsonFilesUnchanged(@TempDir Path directory) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a desktop display");
        Path foodFile = directory.resolve("foods.json");
        Path historyFile = directory.resolve("history.json");
        JsonFoodDataAccessObject foodBank = new JsonFoodDataAccessObject(foodFile);
        foodBank.addFood(salmon());
        var history = new JsonUserHistoryDataAccessObject(historyFile, foodBank);
        LocalDate date = LocalDate.now();
        history.save(new DailyMealPlan("plan", date), new MealSchedule(List.of(new MealSlot("dinner", "Dinner"))));
        byte[] originalFoods = Files.readAllBytes(foodFile);
        byte[] originalHistory = Files.readAllBytes(historyFile);

        GenerateMealView[] view = new GenerateMealView[1];
        JFrame[] frame = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            view[0] = new AppBuilder(foodBank, history).buildGenerateMealView(service(terms -> List.of(recipe())));
            frame[0] = new JFrame();
            frame[0].setContentPane(view[0]);
            frame[0].pack();
            frame[0].setVisible(true);
            prepareSearch(view[0]);
        });

        try {
            clickAndWait(view[0], "Generate meal");
            assertArrayEquals(originalHistory, Files.readAllBytes(historyFile));
            AtomicReference<Throwable> dialogFailure = new AtomicReference<>();
            SwingUtilities.invokeAndWait(() -> {
                find(view[0], JTabbedPane.class, tabs -> true).setSelectedIndex(0);
                SwingUtilities.invokeLater(() -> {
                    try {
                        JDialog dialog = findOwnedSaveDialog(frame[0]);
                        assertTrue(find(dialog, JButton.class, button -> "Save Dish".equals(button.getText())).isEnabled());
                        click(dialog, "Cancel");
                    } catch (Throwable failure) {
                        dialogFailure.set(failure);
                        for (Window window : frame[0].getOwnedWindows()) {
                            window.dispose();
                        }
                    }
                });
                click(view[0], "Add Dish to Meal Plan");
            });
            assertNull(dialogFailure.get());
            assertArrayEquals(originalHistory, Files.readAllBytes(historyFile));
            assertArrayEquals(originalFoods, Files.readAllBytes(foodFile));
        } finally {
            SwingUtilities.invokeAndWait(() -> frame[0].dispose());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"complete", "missing protein", "missing main calories", "missing supplementary", "zero subtotal"})
    void previewsAndSavesTheSameServingAfterPendingEdit(String scenario, @TempDir Path directory) throws Exception {
        assumeFalse(GraphicsEnvironment.isHeadless(), "Requires a desktop display");
        boolean missingProtein = scenario.equals("missing protein");
        boolean missingCalories = scenario.equals("missing main calories");
        boolean missingSupplementary = scenario.equals("missing supplementary");
        boolean zeroSubtotal = scenario.equals("zero subtotal");
        boolean adjusted = !missingCalories && !zeroSubtotal;
        boolean partial = missingProtein || missingCalories || missingSupplementary || zeroSubtotal;
        Path foodFile = directory.resolve("foods.json");
        Path historyFile = directory.resolve("history.json");
        JsonFoodDataAccessObject foodBank = new JsonFoodDataAccessObject(foodFile);
        foodBank.addFood(salmon());
        foodBank.addFood(new FoodItem("avocado", "Avocado", new NutritionTotals(160, 2, 8.8, 15)));
        LocalDate date = LocalDate.now();
        var history = new JsonUserHistoryDataAccessObject(historyFile, foodBank);
        PlannedMeal breakfast = new PlannedMeal("breakfast-meal", "breakfast", List.of(FoodPortion.from(salmon(), 50)));
        double previousCalories = breakfast.getTotalNutrition().getCalories();
        history.save(new DailyMealPlan("plan", date, List.of(breakfast)),
                new MealSchedule(List.of(new MealSlot("breakfast", "Breakfast"))));
        byte[] originalFoods = Files.readAllBytes(foodFile);
        byte[] originalHistory = Files.readAllBytes(historyFile);
        AtomicInteger searches = new AtomicInteger();
        AtomicInteger lookups = new AtomicInteger();
        GenerateMealView[] view = new GenerateMealView[1];
        JFrame[] frame = new JFrame[1];
        SwingUtilities.invokeAndWait(() -> {
            RecipeSearchHelper search = new RecipeSearchHelper(List.of(gateway("Test source", terms -> {
                searches.incrementAndGet();
                return List.of(new RecipeSearchDataAccessInterface.Match("salad", "Salmon Avocado Salad", 1, List.of(),
                        List.of(new RecipeSearchDataAccessInterface.Ingredient("Salmon", "400 g", null),
                                new RecipeSearchDataAccessInterface.Ingredient("Avocado", "408 g", null),
                                new RecipeSearchDataAccessInterface.Ingredient("Olive Oil", "10 g", null))));
            })), null, name -> {
                lookups.incrementAndGet();
                return missingSupplementary ? List.of()
                        : List.of(new IngredientNutrition("Olive Oil", 900, new Macros(0.0, 0.0, 100.0)));
            });
            view[0] = new AppBuilder(foodBank, history).buildGenerateMealView(search);
            frame[0] = new JFrame();
            frame[0].setContentPane(view[0]);
            frame[0].pack();
            frame[0].setVisible(true);
            prepareSearch(view[0]);
            field(view[0], "Target calories (kcal)").setText("400");
        });

        // A pending edit changes the main-ingredient subtotal from 1452.8 to 1352.8 kcal.
        double ratio = adjusted ? 400 / (700 + 408 * 1.6) : 1;
        try {
            clickAndWait(view[0], "Generate meal");
            AtomicReference<Throwable> dialogFailure = new AtomicReference<>();
            SwingUtilities.invokeAndWait(() -> {
                find(view[0], JTabbedPane.class, ignored -> true).setSelectedIndex(0);
                JTable table = find(view[0], JTable.class, ignored -> true);
                editCell(table, 0, 1, "-1");
                click(view[0], "Add Dish to Meal Plan");
                assertLabel(view[0],
                        "Enter a positive weight and nonnegative nutrition values, or leave unknown fields blank.");
                assertEquals(0, frame[0].getOwnedWindows().length);

                if (missingProtein) {
                    editCell(table, 0, 5, "");
                }
                if (missingCalories) {
                    editCell(table, 1, 4, "");
                }
                if (zeroSubtotal) {
                    editCell(table, 0, 4, "0");
                    editCell(table, 1, 4, "0");
                }
                assertTrue(table.editCellAt(0, 1));
                ((JTextField) table.getEditorComponent()).setText("350");
                SwingUtilities.invokeLater(() -> {
                    try {
                        JDialog dialog = findOwnedSaveDialog(frame[0]);
                        JButton save = find(dialog, JButton.class, button -> "Save Dish".equals(button.getText()));
                        String preview = find(dialog, JTextArea.class, ignored -> true).getText();
                        String expectedCalories = zeroSubtotal ? "Partial original portion · 0 kcal"
                                : missingCalories ? "Partial original portion · 700 known kcal"
                                : missingSupplementary ? "400 known kcal" : "400 kcal";
                        assertTrue(preview.contains(expectedCalories), preview);
                        assertTrue(preview.contains("Saved subtotal covers main ingredients only."));
                        String salmonGrams = adjusted ? "103.49 g" : "350 g";
                        String avocadoGrams = adjusted ? "120.64 g" : "408 g";
                        assertTrue(preview.contains("Salmon — " + salmonGrams), preview);
                        assertTrue(preview.contains("Avocado — " + avocadoGrams), preview);
                        if (adjusted) {
                            assertEquals(salmonGrams, table.getValueAt(0, 2));
                            assertEquals(avocadoGrams, table.getValueAt(1, 2));
                            assertTrue(preview.contains(missingProtein ? "Protein 2.41 known g"
                                    : missingSupplementary ? "Protein 23.11 known g" : "Protein 23.11 g"), preview);
                        }
                        assertFalse(preview.contains("Olive Oil —"));
                        if (missingCalories) {
                            assertTrue(preview.contains("Resolve Avocado calories"));
                        }
                        assertArrayEquals(originalHistory, Files.readAllBytes(historyFile));
                        if (partial) {
                            JCheckBox confirm = find(dialog, JCheckBox.class, ignored -> true);
                            assertFalse(save.isEnabled());
                            assertFalse(confirm.isSelected());
                            confirm.doClick(0);
                        }
                        assertTrue(save.isEnabled());
                        save.doClick(0);
                        assertFalse(dialog.isShowing(), "Successful save closes the dialog");
                    } catch (Throwable failure) {
                        dialogFailure.set(failure);
                        for (Window window : frame[0].getOwnedWindows()) {
                            window.dispose();
                        }
                    }
                });
                click(view[0], "Add Dish to Meal Plan");
                assertEquals("350.0", table.getValueAt(0, 1));
            });
            assertNull(dialogFailure.get());
            var reopened = new JsonUserHistoryDataAccessObject(historyFile, foodBank);
            PlannedMeal saved = reopened.findPlanByDate(date).getMealBySlotId("breakfast");
            assertEquals(2, saved.getPortions().size());
            FoodPortion dish = saved.getPortions().get(1);
            double calories = zeroSubtotal ? 0 : missingCalories ? 700 : 400;
            assertEquals(calories, saved.getTotalNutrition().getCalories() - previousCalories, 1e-9);
            assertEquals(758 * ratio, dish.getQuantityGrams(), 1e-9);
            assertEquals(calories, dish.getNutrition().getCalories(), 1e-9);
            assertEquals(((missingProtein ? 0 : 70) + 8.16) * ratio, dish.getNutrition().getProtein(), 1e-9);
            assertEquals(35.904 * ratio, dish.getNutrition().getCarbs(), 1e-9);
            assertEquals(96.2 * ratio, dish.getNutrition().getFat(), 1e-9);
            assertFalse(dish.hasPartialWeight());
            assertEquals(!missingCalories && !missingSupplementary,
                    dish.getNutrition().isKnown(NutritionTotals.MISSING_CALORIES));
            assertEquals(!missingProtein && !missingSupplementary,
                    dish.getNutrition().isKnown(NutritionTotals.MISSING_PROTEIN));
            assertArrayEquals(originalFoods, Files.readAllBytes(foodFile));
            assertEquals(1, searches.get());
            assertEquals(1, lookups.get());
        } finally {
            SwingUtilities.invokeAndWait(() -> frame[0].dispose());
        }
    }

    private static JDialog findOwnedSaveDialog(JFrame owner) {
        for (Window window : owner.getOwnedWindows()) {
            if (window.isShowing() && window instanceof JDialog) {
                return (JDialog) window;
            }
        }
        throw new AssertionError("No open save dialog");
    }

    @Test
    void displaysRecipeButDisablesSavingWhenCombinedMacrosOverflow() throws Exception {
        var macros = new RecipeSearchDataAccessInterface.Macros(Double.MAX_VALUE, 0.0, 0.0);
        var search = service(terms -> List.of(recipe(
                new RecipeSearchDataAccessInterface.Ingredient("Tofu", "100 g", 100.0, macros),
                new RecipeSearchDataAccessInterface.Ingredient("Lentils", "100 g", 100.0, macros))));

        searchAndWait(controllerWith(search), 600);

        GenerateMealViewModel.Recipe selected = viewModel.getRecipes().get(0);
        assertFalse(selected.canSave());
        assertEquals("Recipe weight or nutrition is out of range.", selected.saveUnavailableReason);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(doubles = {-1, Double.NaN, Double.POSITIVE_INFINITY})
    void disablesSavingWhenRequiredRecipeNutritionIsInvalid(Double calories) throws Exception {
        var macros = new RecipeSearchDataAccessInterface.Macros(2.0, 3.0, 4.0);
        var row = new RecipeSearchOutputData.Row("Salmon", 100.0, calories, "100 g", macros);
        var main = new RecipeSearchOutputData.MainIngredients(List.of(row), 100.0, calories, macros);
        var candidate = new RecipeSearchOutputData.Recipe("Test source", "Salmon",
                List.of(), List.of(row), calories, "", main);
        var controller = controllerWith(request -> new RecipeSearchOutputData(List.of(candidate)));

        searchAndWait(controller, 200);

        GenerateMealViewModel.Recipe selected = viewModel.getRecipes().get(0);
        assertFalse(selected.canSave());
        assertEquals("Main ingredient nutrition is incomplete.", selected.saveUnavailableReason);
    }

    private static void prepareSearch(GenerateMealView view) {
        JTextField search = field(view, "Search ingredients");
        search.setText("Salmon");
        search.postActionEvent();
        field(view, "Target calories (kcal)").setText("200");
    }

    private static JTextField field(Container view, String label) {
        return (JTextField) find(view, JLabel.class, candidate -> label.equals(candidate.getText())).getLabelFor();
    }

    private static JList<?> ingredientResults(GenerateMealView view) {
        return find(view, JList.class, ignored -> true);
    }

    private static List<String> resultNames(JList<?> results) {
        List<String> names = new ArrayList<>();
        for (int index = 0; index < results.getModel().getSize(); index++) {
            names.add(((GenerateMealViewModel.Ingredient) results.getModel().getElementAt(index)).getName());
        }
        return names;
    }

    private static boolean isVisibleInView(Component component) {
        for (Component parent = component; parent != null; parent = parent.getParent()) {
            if (!parent.isVisible()) {
                return false;
            }
        }
        return true;
    }

    private static void pressSearchKey(JTextField search, String key) {
        Object binding = search.getInputMap().get(KeyStroke.getKeyStroke(key));
        search.getActionMap().get(binding).actionPerformed(
                new ActionEvent(search, ActionEvent.ACTION_PERFORMED, key));
    }

    private static void clickResult(JList<?> results, int index) {
        results.setSize(results.getPreferredSize());
        Rectangle cell = results.getCellBounds(index, index);
        results.dispatchEvent(new MouseEvent(results, MouseEvent.MOUSE_CLICKED, System.currentTimeMillis(),
                0, cell.x + 1, cell.y + 1, 1, false, MouseEvent.BUTTON1));
    }

    private static RecipeSearchOutputData recipeResult(String title) {
        return new RecipeSearchOutputData("Test source", title, List.of(),
                List.of(new RecipeSearchOutputData.Row("Salmon", 100.0, 200.0, "100 g")), 200.0);
    }

    /**
     * Verifies that a portion generated from a saved Food Bank item
     * can be added to an existing meal plan.
     *
     * <p>The test copies the generated weight into the meal planning
     * form, as a user would.
     */
    @Test
    void generatesFromSavedFoodAndUsesThePortionInAMealPlan() throws Exception {
        InMemoryFoodDataAccessObject foodBankRepository = new InMemoryFoodDataAccessObject();
        AppBuilder app = new AppBuilder(foodBankRepository);
        RecipeSearchDataAccessInterface gateway = new RecipeSearchDataAccessInterface() {
            @Override
            public String source() {
                return "Test source";
            }

            @Override
            public List<Match> findRecipes(List<String> terms) {
                assertEquals(List.of("salmon"), terms);
                return List.of(new Match("1", "Grilled Salmon", 1, List.of("Olive Oil"),
                        List.of(new Ingredient("Salmon", "200 g", null),
                                new Ingredient("Olive Oil", "10 g", 90.0, new Macros(0.0, 0.0, 10.0)))));
            }
        };
        RecipeSearchHelper recipeSearch = new RecipeSearchHelper(List.of(gateway), null);

        GenerateMealView[] generator = new GenerateMealView[1];
        SwingUtilities.invokeAndWait(() -> {
            generator[0] = app.buildGenerateMealView(recipeSearch);
            assertLabel(generator[0], "0 selected");
            assertLabel(generator[0], "Use the Add Food tab to save ingredients to your Food Bank.");

            foodBankRepository.addFood(salmon());

            FoodBankView foodBank = app.buildFoodBankView();
            foodBank.refreshFoodBank();
            JTable foods = find(foodBank, JTable.class, ignored -> true);
            assertEquals(1, foods.getRowCount());
            assertEquals("Salmon", foods.getValueAt(0, 0));

            generator[0].refreshIngredients();
            prepareSearch(generator[0]);
            generator[0].refreshIngredients();
            assertLabel(generator[0], "Salmon (200 kcal/100 g)");
            assertLabel(generator[0], "1 selected");
        });

        clickAndWait(generator[0], "Generate meal");

        SwingUtilities.invokeAndWait(() -> {
            JTabbedPane tabs = find(generator[0], JTabbedPane.class, ignored -> true);
            assertEquals(1, tabs.getTabCount());
            assertEquals(-1, tabs.getSelectedIndex());
            tabs.setSelectedIndex(0);
            JTable table = find(generator[0], JTable.class, ignored -> true);
            assertEquals(2, table.getRowCount());
            assertEquals("100 g", table.getValueAt(0, 2));
            assertEquals("200", table.getValueAt(0, 3));
            assertEquals("200.0", table.getValueAt(0, 1));
            assertEquals("20.0", table.getValueAt(0, 5));
            assertEquals("0.0", table.getValueAt(0, 6));
            assertEquals("10.0", table.getValueAt(0, 7));
            assertEquals("5 g", table.getValueAt(1, 2));
            assertEquals("45", table.getValueAt(1, 3));

            LocalDate date = LocalDate.of(2026, 1, 15);
            CreatePlanView createPlan = app.buildCreatePlanView();
            setFields(createPlan, List.of(date.toString(), "Dinner"));
            click(createPlan, "Create Plan");
            assertLabel(createPlan, "Plan created for " + date);

            AddPlannedMealView plannedMeal = app.buildAddPlannedMealView();
            String grams = table.getValueAt(0, 2).toString().replace(" g", "");
            setFields(plannedMeal, List.of(date.toString(), grams, ""));
            click(plannedMeal, "Load Options");
            JComboBox<?> foodOptions = find(plannedMeal, JComboBox.class,
                    options -> options.getItemCount() > 0 && "Salmon".equals(options.getItemAt(0).toString()));
            assertEquals(1, foodOptions.getItemCount());
            click(plannedMeal, "Add to Planned Meal");
            assertLabel(plannedMeal, "Food added. Meal total: 200.0 kcal, 20.0 g protein.");
        });
    }

    @Test
    void displaysThreeTabsAndRendersOnlyTheSelectedRecipe() throws Exception {
        RecipeSearchOutputData.Recipe roast = new RecipeSearchOutputData.Recipe(
                "Test source", "Roast Salmon", List.of(),
                List.of(new RecipeSearchOutputData.Row("Salmon", 100.0, 200.0, "100 g")),
                200.0, "Roast the salmon.");
        RecipeSearchOutputData.Recipe lemon = new RecipeSearchOutputData.Recipe(
                "Test source", "Lemon Salmon", List.of("Lemon"),
                List.of(new RecipeSearchOutputData.Row("Salmon", 125.0, 250.0, "150 g")),
                250.0, "Serve with lemon.");
        RecipeSearchOutputData.Recipe grilled = new RecipeSearchOutputData.Recipe(
                "Test source", "Grilled Salmon", List.of(),
                List.of(new RecipeSearchOutputData.Row("Salmon", 150.0, null, "150 g")),
                null, "");
        AtomicInteger requests = new AtomicInteger();
        RecipeSearchInterface search = input -> {
            if (requests.getAndIncrement() == 0) {
                return new RecipeSearchOutputData(List.of(roast, lemon, grilled));
            }
            return new RecipeSearchOutputData(List.of(roast));
        };

        InMemoryFoodDataAccessObject foodBankRepository = new InMemoryFoodDataAccessObject();
        AppBuilder app = new AppBuilder(foodBankRepository);
        GenerateMealView[] view = new GenerateMealView[1];
        AtomicBoolean renderedOffEdt = new AtomicBoolean();
        SwingUtilities.invokeAndWait(() -> {
            foodBankRepository.addFood(salmon());
            view[0] = app.buildGenerateMealView(search);
            JTable table = find(view[0], JTable.class, ignored -> true);
            table.getModel().addTableModelListener(event -> {
                if (table.getRowCount() > 0 && !SwingUtilities.isEventDispatchThread()) {
                    renderedOffEdt.set(true);
                }
            });
            prepareSearch(view[0]);
        });

        clickAndWait(view[0], "Generate meal");

        SwingUtilities.invokeAndWait(() -> {
            JTabbedPane tabs = find(view[0], JTabbedPane.class, ignored -> true);
            JTable table = find(view[0], JTable.class, ignored -> true);
            JTextArea steps = find(view[0], JTextArea.class, ignored -> true);
            assertEquals(3, tabs.getTabCount());
            assertEquals("Roast Salmon", tabs.getTitleAt(0));
            assertEquals("Lemon Salmon", tabs.getTitleAt(1));
            assertEquals("Grilled Salmon", tabs.getTitleAt(2));
            assertEquals(-1, tabs.getSelectedIndex());
            assertLabel(view[0], "Select a recipe.");
            assertEquals(0, table.getRowCount());
            assertEquals("", steps.getText());

            tabs.setSelectedIndex(1);
            assertLabel(view[0], "Lemon Salmon (Test source)");
            assertEquals("125 g", table.getValueAt(0, 2));
            assertEquals("Serve with lemon.", steps.getText());
            JToggleButton disclosure = find(view[0], JToggleButton.class,
                    button -> "Show cooking instructions".equals(button.getText()));
            assertFalse(isVisibleInView(steps));
            disclosure.doClick(0);
            assertTrue(isVisibleInView(steps));

            tabs.setSelectedIndex(2);
            assertEquals("150 g", table.getValueAt(0, 1));
            assertEquals("—", table.getValueAt(0, 2));
            assertFalse(disclosure.isVisible());
        });
        assertEquals(1, requests.get());
        assertFalse(renderedOffEdt.get(), "Recipe rows must be rendered on the EDT");

        clickAndWait(view[0], "Generate meal");

        SwingUtilities.invokeAndWait(() -> {
            JTabbedPane tabs = find(view[0], JTabbedPane.class, ignored -> true);
            assertEquals(1, tabs.getTabCount());
            assertEquals(-1, tabs.getSelectedIndex());
            assertEquals(0, find(view[0], JTable.class, ignored -> true).getRowCount());
            assertEquals("", find(view[0], JTextArea.class, ignored -> true).getText());
        });
    }

    @Test
    void scalesDespiteUnknownSupplementaryNutrition() throws Exception {
        GenerateMealController controller = controllerWith(service(terms -> {
            assertEquals(List.of("salmon"), terms);
            return List.of(recipe(new RecipeSearchDataAccessInterface.Ingredient("Olive Oil", "10 g", null)));
        }));

        searchAndWait(controller, 200);

        assertTrue(viewModel.getRecipeTitle().contains("Grilled Salmon"));
        assertTrue(viewModel.getMissingIngredients().contains("Needs correction · Olive Oil"));
        assertTrue(viewModel.getStatus().contains("Adjusted serving"));
        assertEquals("100 g", viewModel.getRows().get(0).amount);
        assertEquals("5 g", viewModel.getRows().get(1).amount);
    }

    @Test
    void omitsMissingWarningWhenAllIngredientsAreSelected() throws Exception {
        RecipeSearchHelper search = service(terms -> List.of(recipe()));
        searchAndWait(controllerWith(search), 200);
        assertFalse(viewModel.getMissingIngredients().contains("Missing ingredients:"));
        assertEquals("200", viewModel.getRows().get(0).calories);
    }

    @Test
    void retainsOriginalPortionsWhenExternalNutritionLookupFails() throws Exception {
        RecipeSearchDataAccessInterface source = gateway("Spoonacular", terms ->
                List.of(recipe(new RecipeSearchDataAccessInterface.Ingredient("Avocado", "50 g", null))));
        RecipeSearchHelper search = new RecipeSearchHelper(List.of(source), null, ingredient -> {
            throw new IOException("Nutrition lookup unavailable");
        });

        Executor onEdt = task -> {
            if (SwingUtilities.isEventDispatchThread()) {
                task.run();
            } else {
                SwingUtilities.invokeLater(task);
            }
        };
        GenerateMealController controller = controllerWith(search, onEdt);
        AtomicReference<GenerateMealView> view = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> view.set(new GenerateMealView(controller, viewModel)));
        searchAndWait(controller, 500);

        assertEquals("Original recipe amounts", viewModel.getTableTitle());
        assertTrue(viewModel.getStatus().contains("Calorie target not applied"));
        assertEquals("200 g", viewModel.getRows().get(0).amount);
        assertEquals("50 g", viewModel.getRows().get(1).amount);
        assertEquals("—", viewModel.getRows().get(1).calories);
        assertTrue(viewModel.getRecipes().get(0).canSave());
        assertTrue(viewModel.getRecipes().get(0).isIncomplete());
        SwingUtilities.invokeAndWait(() -> {
            find(view.get(), JTabbedPane.class, tabs -> true).setSelectedIndex(0);
            assertLabel(view.get(), "Incomplete · totals include known values only");
            assertTrue(find(view.get(), JButton.class,
                    button -> "Add Dish to Meal Plan".equals(button.getText())).isEnabled());
        });
    }

    @Test
    void correctsOriginalIngredientsAndSavesOnlyTheFinalizedAdjustedDish() throws Exception {
        InMemoryFoodDataAccessObject foodBank = new InMemoryFoodDataAccessObject();
        foodBank.addFood(salmon());
        InMemoryMealPlanDataAccessObject plans = new InMemoryMealPlanDataAccessObject(foodBank);
        LocalDate date = LocalDate.now().plusDays(1);
        PlannedMeal dinner = new PlannedMeal("dinner-meal", "dinner");
        plans.save(new DailyMealPlan("plan", date, List.of(dinner)),
                new MealSchedule(List.of(new MealSlot("dinner", "Dinner"))));

        AtomicInteger searches = new AtomicInteger();
        AtomicInteger lookups = new AtomicInteger();
        RecipeSearchHelper search = new RecipeSearchHelper(List.of(gateway("Recipe source", terms -> {
            searches.incrementAndGet();
            return List.of(recipe(new RecipeSearchDataAccessInterface.Ingredient("Glaze", "to taste", null)));
        })), null, name -> {
            assertFalse(SwingUtilities.isEventDispatchThread());
            lookups.incrementAndGet();
            return List.of(new IngredientNutrition("Glaze", 900,
                    new Macros(0.0, null, 100.0)));
        });
        GenerateMealPresenter presenter = new GenerateMealPresenter(viewModel, task -> {
            if (SwingUtilities.isEventDispatchThread()) {
                task.run();
            } else {
                SwingUtilities.invokeLater(task);
            }
        });
        GenerateMealController controller = new GenerateMealController(
                new GenerateMealInteractor(new GenerateMealDataAccessAdapter(foodBank), presenter, search),
                new SaveGeneratedDishInteractor(new SaveGeneratedDishDataAccessAdapter(plans), presenter));
        GenerateMealView[] view = new GenerateMealView[1];
        SwingUtilities.invokeAndWait(() -> {
            view[0] = new GenerateMealView(controller, viewModel);
            prepareSearch(view[0]);
            field(view[0], "Target calories (kcal)").setText("245");
        });
        clickAndWait(view[0], "Generate meal");
        SwingUtilities.invokeAndWait(() -> {
            JTabbedPane tabs = find(view[0], JTabbedPane.class, ignored -> true);
            tabs.setSelectedIndex(0);
            JTable table = find(view[0], JTable.class, ignored -> true);
            table.changeSelection(1, 1, false, false);
            JButton save = find(view[0], JButton.class, button -> "Add Dish to Meal Plan".equals(button.getText()));
            assertTrue(save.isEnabled());
            assertTrue(viewModel.getRecipes().get(0).isIncomplete());
            assertEquals("Original recipe amounts", viewModel.getTableTitle());
            assertEquals("", table.getValueAt(1, 1));
            assertEquals("900.0", table.getValueAt(1, 4));
            assertFalse(table.isCellEditable(1, 2));
            Color missing = table.prepareRenderer(table.getCellRenderer(1, 6), 1, 6).getBackground();
            assertFalse(table.getBackground().equals(missing));

            editCell(table, 1, 1, "-10");
            assertLabel(view[0],
                    "Enter a positive weight and nonnegative nutrition values, or leave unknown fields blank.");
            assertEquals("", table.getValueAt(1, 1));

            editCell(table, 1, 1, "10");
            assertEquals(0, tabs.getSelectedIndex());
            assertEquals(1, table.getSelectedRow());
            assertEquals(1, table.getSelectedColumn());
            assertEquals("100 g", table.getValueAt(0, 2));
            assertEquals("5 g", table.getValueAt(1, 2));
            assertEquals("45", table.getValueAt(1, 3));
            assertEquals("10.0", table.getValueAt(1, 1));
            assertEquals("", table.getValueAt(1, 6));
            assertTrue(viewModel.getRecipes().get(0).isIncomplete());
            assertLabel(view[0], "Incomplete · totals include known values only");

            table.changeSelection(1, 6, false, false);
            assertTrue(table.editCellAt(1, 6));
            ((JTextField) table.getEditorComponent()).setText("0");
            Object tabAction = table.getInputMap(JComponent.WHEN_ANCESTOR_OF_FOCUSED_COMPONENT)
                    .get(KeyStroke.getKeyStroke("TAB"));
            table.getActionMap().get(tabAction).actionPerformed(new ActionEvent(table, ActionEvent.ACTION_PERFORMED, ""));
            assertFalse(table.isEditing());
            assertEquals("0.0", table.getValueAt(1, 6));
            assertFalse(viewModel.getRecipes().get(0).isIncomplete());
            editCell(table, 1, 4, "NaN");
            assertEquals("900.0", table.getValueAt(1, 4));
            editCell(table, 1, 4, "800");
            assertTrue(save.isEnabled());
            assertTrue(viewModel.getStatus().contains("Adjusted serving · 245 kcal"));
            assertTrue(viewModel.getRecipes().get(0).originalSummary.contains("480 kcal"));
            assertEquals("102.08 g", table.getValueAt(0, 2));
            assertEquals("5.1 g", table.getValueAt(1, 2));
            assertTrue(plans.findPlanByDate(date).getMealBySlotId("dinner").getPortions().isEmpty());

            controller.saveDish(date, "dinner", viewModel.getRecipes().get(0));
            FoodPortion dish = plans.findPlanByDate(date).getMealBySlotId("dinner").getPortions().get(0);
            double adjustedRatio = 245.0 / 480;
            assertEquals(210 * adjustedRatio, dish.getQuantityGrams(), 1e-9);
            assertEquals(245, dish.getNutrition().getCalories(), 1e-9);
            assertEquals(40 * adjustedRatio, dish.getNutrition().getProtein(), 1e-9);
            assertEquals(30 * adjustedRatio, dish.getNutrition().getFat(), 1e-9);

            editCell(table, 1, 1, "");
            assertTrue(save.isEnabled());
            assertTrue(viewModel.getRecipes().get(0).isIncomplete());
            assertEquals("—", table.getValueAt(0, 2));
            assertEquals("Original recipe amounts", viewModel.getTableTitle());
        });
        assertEquals(1, searches.get());
        assertEquals(1, lookups.get());
        assertEquals(1, foodBank.getAllFoods().size());
    }

    private static void editCell(JTable table, int row, int column, String value) {
        assertTrue(table.editCellAt(row, column));
        JTextField editor = (JTextField) table.getEditorComponent();
        editor.setText(value);
        editor.postActionEvent();
        assertFalse(table.isEditing());
    }

    @Test
    void unresolvedSeasoningsKeepTheAdjustedServingIncomplete() throws Exception {
        RecipeSearchHelper search = service(terms -> List.of(recipe(
                new RecipeSearchDataAccessInterface.Ingredient("Salt", "a pinch", null),
                new RecipeSearchDataAccessInterface.Ingredient("Pepper", null, null))));

        searchAndWait(controllerWith(search), 250);

        assertEquals("Scaled recipe amounts", viewModel.getTableTitle());
        assertEquals("Needs correction · Salt, Pepper", viewModel.getMissingIngredients());
        assertEquals("125 g", viewModel.getRows().get(0).amount);
        assertEquals("a pinch (original)", viewModel.getRows().get(1).amount);
        assertEquals("—", viewModel.getRows().get(2).calories);
        assertTrue(viewModel.getRecipes().get(0).isIncomplete());
    }

    /**
     * Verifies that success and failure are both published on the Swing
     * event dispatch thread.
     *
     * <p>The second search returns no matches so the test can check
     * that a failed search clears the previous result.
     */
    @Test
    void publishesSuccessfulAndFailedSearchResultsOnEdt() throws Exception {
        AtomicInteger updates = new AtomicInteger();
        AtomicBoolean updatedOffEdt = new AtomicBoolean();
        viewModel.addResultListener(event -> {
            if (!SwingUtilities.isEventDispatchThread()) {
                updatedOffEdt.set(true);
            }
            updates.incrementAndGet();
        });
        AtomicInteger requests = new AtomicInteger();
        RecipeSearchDataAccessInterface.Match match =
                recipe(new RecipeSearchDataAccessInterface.Ingredient("Olive Oil", "10 g", null));
        RecipeSearchHelper search = service(terms ->
                requests.getAndIncrement() == 0 ? List.of(match) : List.of());
        GenerateMealController controller = controllerWith(search, SwingUtilities::invokeLater);
        searchAndWait(controller, 200);
        assertEquals(2, viewModel.getRows().size());
        assertFalse(viewModel.getRecipeTitle().isEmpty());
        assertFalse(viewModel.getMissingIngredients().isEmpty());

        searchAndWait(controller, 200);

        assertTrue(viewModel.getRows().isEmpty());
        assertEquals("", viewModel.getRecipeTitle());
        assertEquals("", viewModel.getMissingIngredients());
        assertTrue(viewModel.getStatus().contains("No recipe could be loaded"));
        assertEquals(2, updates.get());
        assertFalse(updatedOffEdt.get(), "ViewModel results must be published on the EDT");
    }

    @Test
    void publishesEachCandidateWithItsOwnDisplayedDetailsAndClearsOnFailure() throws Exception {
        RecipeSearchOutputData.Recipe first = new RecipeSearchOutputData.Recipe(
                "Test source", "First Salmon", List.of(),
                List.of(new RecipeSearchOutputData.Row("Salmon", 100.0, 200.0, "100 g")),
                200.0, "Roast the salmon.");
        RecipeSearchOutputData.Recipe second = new RecipeSearchOutputData.Recipe(
                "Test source", "Second Salmon", List.of("Lemon"),
                List.of(new RecipeSearchOutputData.Row("Salmon", 150.0, null, "150 g")),
                null, "Serve with lemon.");
        AtomicInteger requests = new AtomicInteger();
        GenerateMealController controller = controllerWith(input -> {
            if (requests.getAndIncrement() == 0) {
                return new RecipeSearchOutputData(List.of(first, second));
            }
            throw new IOException("No matches");
        });

        searchAndWait(controller, 200);

        assertEquals(2, viewModel.getRecipes().size());
        assertEquals("First Salmon", viewModel.getRecipes().get(0).tabTitle);
        assertEquals("Second Salmon", viewModel.getRecipes().get(1).tabTitle);
        assertEquals("Serve with lemon.", viewModel.getRecipes().get(1).instructions);
        assertEquals("150 g", viewModel.getRecipes().get(1).rows.get(0).amount);
        assertEquals("Missing ingredients: Lemon", viewModel.getRecipes().get(1).missingIngredients);

        searchAndWait(controller, 200);

        assertTrue(viewModel.getRecipes().isEmpty());
        assertTrue(viewModel.getSearchMessage().contains("No recipe could be loaded"));
    }

    private GenerateMealController controllerWith(RecipeSearchInterface search) {
        return controllerWith(search, Runnable::run);
    }

    private GenerateMealController controllerWith(RecipeSearchInterface search, Executor uiExecutor) {
        InMemoryFoodDataAccessObject foodBank = new InMemoryFoodDataAccessObject();
        foodBank.addFood(salmon());
        GenerateMealPresenter presenter = new GenerateMealPresenter(viewModel, uiExecutor);
        return new GenerateMealController(new GenerateMealInteractor(new GenerateMealDataAccessAdapter(foodBank), presenter, search),
                new SaveGeneratedDishInteractor(new SaveGeneratedDishDataAccessAdapter(
                        new InMemoryMealPlanDataAccessObject(foodBank)), presenter));
    }

    /**
     * Runs a recipe search and waits for queued updates on the Swing
     * event dispatch thread before the test checks the view model.
     */
    private static void searchAndWait(GenerateMealController controller, double target)
            throws Exception {
        controller.searchRecipes(List.of("salmon"), target);
        SwingUtilities.invokeAndWait(() -> { });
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

    private static void setFields(Container view, List<String> values) {
        List<JTextField> fields = new ArrayList<>();
        collectFields(view, fields);
        assertEquals(values.size(), fields.size());
        for (int index = 0; index < values.size(); index++) {
            fields.get(index).setText(values.get(index));
        }
    }

    private static void collectFields(Container parent, List<JTextField> fields) {
        for (Component child : parent.getComponents()) {
            if (child instanceof JTextField) {
                fields.add((JTextField) child);
            } else if (child instanceof Container) {
                collectFields((Container) child, fields);
            }
        }
    }

    private static void click(Container view, String label) {
        JButton button = find(view, JButton.class, candidate -> label.equals(candidate.getText()));
        assertTrue(button.isEnabled());
        button.doClick(0);
    }

    private static void assertLabel(Container view, String text) {
        find(view, JLabel.class, label -> text.equals(label.getText()));
    }

    /**
     * Clicks Generate and waits for the search to finish.
     *
     * <p>The view re-enables the Generate button after applying the result,
     * so the test uses that event to detect completion.
     */
    private static void clickAndWait(GenerateMealView view, String label) throws Exception {
        CountDownLatch requestFinished = new CountDownLatch(1);
        SwingUtilities.invokeAndWait(() -> {
            JButton button = find(view, JButton.class, candidate -> label.equals(candidate.getText()));
            assertTrue(button.isEnabled());
            button.addPropertyChangeListener("enabled", event -> {
                if (Boolean.TRUE.equals(event.getNewValue())) {
                    requestFinished.countDown();
                }
            });
            button.doClick(0);
        });
        assertTrue(requestFinished.await(5, TimeUnit.SECONDS), "Request did not complete: " + label);
    }

    private static <T extends Component> T find(Component component, Class<T> type, Predicate<T> predicate) {
        T match = findIfPresent(component, type, predicate);
        if (match == null) {
            throw new AssertionError("Missing component " + type.getSimpleName());
        }
        return match;
    }

    private static <T extends Component> T findIfPresent(Component component, Class<T> type, Predicate<T> predicate) {
        if (type.isInstance(component) && predicate.test(type.cast(component))) {
            return type.cast(component);
        }
        if (component instanceof Container && !(component instanceof CellRendererPane)) {
            for (Component child : ((Container) component).getComponents()) {
                T match = findIfPresent(child, type, predicate);
                if (match != null) {
                    return match;
                }
            }
        }
        return null;
    }
}
