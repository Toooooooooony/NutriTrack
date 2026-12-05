package integration;

import app.AppBuilder;
import data_access.InMemoryFoodDataAccessObject;
import data_access.InMemoryMealPlanDataAccessObject;
import data_access.JsonFoodDataAccessObject;
import entity.FoodItem;
import entity.NutritionTotals;
import interface_adapter.generate_meal.GenerateMealController;
import interface_adapter.generate_meal.GenerateMealPresenter;
import interface_adapter.generate_meal.GenerateMealViewModel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import use_case.food_bank.FoodBankLookup;
import use_case.meal_generator.generate_meal.GenerateMealInteractor;
import use_case.meal_generator.search_recipe.SearchRecipeDataAccessInterface;
import use_case.meal_generator.search_recipe.SearchRecipeInputBoundary;
import use_case.meal_generator.search_recipe.SearchRecipeInteractor;
import use_case.meal_generator.search_recipe.SearchRecipeOutputData;
import view.AddPlannedMealView;
import view.CreatePlanView;
import view.GenerateMealView;
import view.food_bank.FoodBankView;

import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JTabbedPane;
import javax.swing.JTable;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.Component;
import java.awt.Container;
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
import java.util.function.Function;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import entity.DailyMealPlan;
import entity.FoodPortion;
import entity.MealSchedule;
import entity.MealSlot;
import entity.PlannedMeal;

import use_case.meal_generator.generate_meal.GenerateMealOutputData.MealSlotChoices;
import use_case.meal_generator.generate_meal.GenerateMealOutputData.SaveResult;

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
    void refreshRetainsAnEditedFoodByIdAndRemovesItAfterDeletion() throws Exception {
        InMemoryFoodDataAccessObject repository = new InMemoryFoodDataAccessObject();
        repository.addFood(salmon());
        FoodItem edited = new FoodItem("salmon", "Wild Salmon", new NutritionTotals(245, 20, 0, 10));
        AtomicReference<FoodItem> searchedFood = new AtomicReference<>();
        GenerateMealView[] view = new GenerateMealView[1];
        SwingUtilities.invokeAndWait(() -> {
            view[0] = new AppBuilder(repository).buildGenerateMealView((request, output) -> {
                searchedFood.set(request.getFoods().get(0));
                output.prepareSuccessView(recipeResult("Fresh recipe"));
            });
            prepareSearch(view[0]);
            repository.updateFood(edited);
            view[0].refreshIngredients();
            assertNull(findIfPresent(view[0], JCheckBox.class, box -> box.getText().startsWith("Salmon (")));
            assertTrue(find(view[0], JCheckBox.class, box -> box.getText().equals("Wild Salmon (245 kcal/100 g)"))
                    .isSelected());
        });

        clickAndWait(view[0], "Generate meal");
        assertSame(edited, searchedFood.get());

        SwingUtilities.invokeAndWait(() -> {
            repository.deleteFood(edited.getId());
            view[0].refreshIngredients();
            assertNull(repository.getFoodById(edited.getId()));
            assertNull(findIfPresent(view[0], JCheckBox.class, box -> box.getText().contains("Salmon")));
            assertLabel(view[0], "0 selected");
        });
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void lateCallbackFromCancelledSearchCannotReplaceNewerOutcome(boolean newerSucceeds) throws Exception {
        CountDownLatch oldStarted = new CountDownLatch(1);
        CountDownLatch oldInterrupted = new CountDownLatch(1);
        CountDownLatch releaseOld = new CountDownLatch(1);
        CountDownLatch oldCallbackQueued = new CountDownLatch(1);
        AtomicInteger requests = new AtomicInteger();
        SearchRecipeInputBoundary search = (request, output) -> {
            assertFalse(SwingUtilities.isEventDispatchThread());
            if (requests.getAndIncrement() == 0) {
                oldStarted.countDown();
                try {
                    assertTrue(releaseOld.await(5, TimeUnit.SECONDS));
                } catch (InterruptedException exception) {
                    oldInterrupted.countDown();
                    // Simulate a provider that keeps working after its caller cancels.
                    assertTrue(releaseOld.await(5, TimeUnit.SECONDS));
                }
                if (newerSucceeds) {
                    output.prepareFailView("Old failure");
                } else {
                    output.prepareSuccessView(recipeResult("Old recipe"));
                }
                oldCallbackQueued.countDown();
            } else if (newerSucceeds) {
                output.prepareSuccessView(recipeResult("New recipe"));
            } else {
                output.prepareFailView("New failure");
            }
        };
        Executor onEdt = task -> {
            if (SwingUtilities.isEventDispatchThread()) {
                task.run();
            } else {
                SwingUtilities.invokeLater(task);
            }
        };
        GenerateMealView[] view = new GenerateMealView[1];
        JPanel host = new JPanel();
        try {
            SwingUtilities.invokeAndWait(() -> {
                view[0] = new GenerateMealView(controllerWith(search, onEdt), viewModel);
                host.add(view[0]);
                host.addNotify();
                prepareSearch(view[0]);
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
            assertTrue(oldCallbackQueued.await(5, TimeUnit.SECONDS));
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
        SearchRecipeInputBoundary search = (request, output) -> {
            assertEquals("salmon", request.getFoods().get(0).getId());
            output.prepareSuccessView(recipeResult("Persisted recipe"));
        };
        GenerateMealController controller = new GenerateMealController(new GenerateMealInteractor(
                lookup,
                new InMemoryMealPlanDataAccessObject(new InMemoryFoodDataAccessObject()),
                new GenerateMealPresenter(viewModel, SwingUtilities::invokeLater),
                search));
        searchAndWait(controller, 200);

        assertEquals("Persisted recipe (Test source)", viewModel.getRecipeTitle());
    }

        @Test
        void savesGeneratedDishAsOnePortionAndKeepsTheExistingDinner() throws Exception {
            double targetCalories = 501.23456;
            double scale = targetCalories / 400.0;
            LocalDate date = LocalDate.of(2026, 12, 5);
            InMemoryFoodDataAccessObject foodBank = new InMemoryFoodDataAccessObject();
            foodBank.addFood(salmon());
            InMemoryMealPlanDataAccessObject plans = new InMemoryMealPlanDataAccessObject(foodBank);

            PlannedMeal dinner = new PlannedMeal("dinner-meal", "dinner");
            dinner.addPortion(FoodPortion.from(salmon(), 50));
            DailyMealPlan original = new DailyMealPlan("plan", date, List.of(dinner));
            plans.save(original, new MealSchedule(List.of(new MealSlot("dinner", "Dinner"))));

            SearchRecipeInteractor search = service(terms -> List.of(
                    new SearchRecipeDataAccessInterface.Match(
                            "salad", "Salmon Avocado Salad", 1, List.of("Avocado"),
                            List.of(
                                    new SearchRecipeDataAccessInterface.Ingredient("Salmon", "120 g", null),
                                    new SearchRecipeDataAccessInterface.Ingredient(
                                            "Avocado", "100 g", 160.0,
                                            new SearchRecipeDataAccessInterface.Macros(2.0, 8.8, 15.0))))));
            GenerateMealController controller = new GenerateMealController(new GenerateMealInteractor(
                    foodBank, plans, new GenerateMealPresenter(viewModel, SwingUtilities::invokeLater), search));

            AtomicReference<MealSlotChoices> mealSlots = new AtomicReference<>();
            AtomicReference<SaveResult> saveResult = new AtomicReference<>();
            viewModel.addMealSlotChoicesListener(event -> mealSlots.set((MealSlotChoices) event.getNewValue()));
            viewModel.addSaveResultListener(event -> saveResult.set((SaveResult) event.getNewValue()));

            searchAndWait(controller, targetCalories);
            GenerateMealViewModel.Recipe selected = viewModel.getRecipes().get(0);
            assertEquals("", selected.saveUnavailableReason);
            assertTrue(selected.dishPreview.contains("Main ingredients: 275.68 g · 501.23 kcal"));

            controller.loadMealSlots(date);
            SwingUtilities.invokeAndWait(() -> { });
            assertEquals(date, mealSlots.get().date);
            assertEquals(1, mealSlots.get().options.size());
            assertEquals("Dinner", mealSlots.get().options.get(0).name);

            controller.saveDish(date, mealSlots.get().options.get(0).id, selected.dishSnapshot);
            SwingUtilities.invokeAndWait(() -> { });
            assertTrue(saveResult.get().success);

            DailyMealPlan saved = plans.findPlanByDate(date);
            List<FoodPortion> portions = saved.getMealBySlotId("dinner").getPortions();
            assertEquals(1, dinner.getPortions().size());
            assertEquals(2, portions.size());
            assertEquals("Salmon", portions.get(0).getFoodName());
            assertEquals("Salmon Avocado Salad", portions.get(1).getFoodName());
            assertEquals(220.0 * scale, portions.get(1).getQuantityGrams(), 1e-9);
            NutritionTotals nutrition = portions.get(1).getNutrition();
            assertEquals(targetCalories, nutrition.getCalories(), 1e-9);
            assertEquals(26.0 * scale, nutrition.getProtein(), 1e-9);
            assertEquals(8.8 * scale, nutrition.getCarbs(), 1e-9);
            assertEquals(27.0 * scale, nutrition.getFat(), 1e-9);
            assertEquals(100.0 + targetCalories,
                    saved.getMealBySlotId("dinner").getTotalNutrition().getCalories(), 1e-9);

            controller.saveDish(date, "missing-slot", selected.dishSnapshot);
            SwingUtilities.invokeAndWait(() -> { });
            assertFalse(saveResult.get().success);
            assertSame(saved, plans.findPlanByDate(date));
            assertSame(selected, viewModel.getRecipes().get(0));
        }

    private static void prepareSearch(GenerateMealView view) {
        find(view, JCheckBox.class, box -> box.getText().startsWith("Salmon (")).setSelected(true);
        JLabel target = find(view, JLabel.class, label -> "Target calories (kcal)".equals(label.getText()));
        ((JTextField) target.getLabelFor()).setText("200");
    }

    private static SearchRecipeOutputData recipeResult(String title) {
        return new SearchRecipeOutputData("Test source", title, List.of(),
                List.of(new SearchRecipeOutputData.Row("Salmon", 100.0, 200.0, "100 g")), 200.0);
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
        SearchRecipeDataAccessInterface gateway = new SearchRecipeDataAccessInterface() {
            @Override
            public String source() {
                return "Test source";
            }

            @Override
            public List<Match> findRecipes(List<String> terms) {
                assertEquals(List.of("salmon"), terms);
                return List.of(new Match("1", "Grilled Salmon", 1, List.of("Olive Oil"),
                        List.of(new Ingredient("Salmon", "200 g", null),
                                new Ingredient("Olive Oil", "10 g", null))));
            }
        };
        SearchRecipeInteractor recipeSearch = new SearchRecipeInteractor(List.of(gateway), null);

        GenerateMealView[] generator = new GenerateMealView[1];
        SwingUtilities.invokeAndWait(() -> {
            generator[0] = app.buildGenerateMealView(recipeSearch);
            assertNull(findIfPresent(generator[0], JCheckBox.class, ignored -> true));
            assertNull(findIfPresent(generator[0], JComboBox.class, ignored -> true));
            assertLabel(generator[0], "Use the Add Food tab to save ingredients to your Food Bank.");

            foodBankRepository.addFood(salmon());

            FoodBankView foodBank = app.buildFoodBankView();
            foodBank.refreshFoodBank();
            JTable foods = find(foodBank, JTable.class, ignored -> true);
            assertEquals(1, foods.getRowCount());
            assertEquals("Salmon", foods.getValueAt(0, 0));

            generator[0].refreshIngredients();
            find(generator[0], JCheckBox.class, checkbox -> checkbox.getText().startsWith("Salmon"))
                    .setSelected(true);
            generator[0].refreshIngredients();
            assertTrue(find(generator[0], JCheckBox.class, checkbox -> checkbox.getText().startsWith("Salmon"))
                    .isSelected());
            JLabel target = find(generator[0], JLabel.class,
                    label -> "Target calories (kcal)".equals(label.getText()));
            ((JTextField) target.getLabelFor()).setText("200");
        });

        clickAndWait(generator[0], "Generate meal");

        SwingUtilities.invokeAndWait(() -> {
            JTabbedPane tabs = find(generator[0], JTabbedPane.class, ignored -> true);
            assertEquals(1, tabs.getTabCount());
            assertEquals(-1, tabs.getSelectedIndex());
            tabs.setSelectedIndex(0);
            JTable table = find(generator[0], JTable.class, ignored -> true);
            assertEquals(2, table.getRowCount());
            assertEquals("100 g", table.getValueAt(0, 1));
            assertEquals("200", table.getValueAt(0, 2));
            assertEquals("Protein (g)", table.getColumnName(3));
            assertEquals("Carbs (g)", table.getColumnName(4));
            assertEquals("Fat (g)", table.getColumnName(5));
            assertEquals("20", table.getValueAt(0, 3));
            assertEquals("0", table.getValueAt(0, 4));
            assertEquals("10", table.getValueAt(0, 5));
            assertEquals("—", table.getValueAt(1, 3));
            find(generator[0], JLabel.class, label -> label.getText().contains("Missing ingredients: Olive Oil"));

            LocalDate date = LocalDate.of(2026, 1, 15);
            CreatePlanView createPlan = app.buildCreatePlanView();
            setFields(createPlan, List.of(date.toString(), "Dinner"));
            click(createPlan, "Create Plan");
            assertLabel(createPlan, "Plan created for " + date);

            AddPlannedMealView plannedMeal = app.buildAddPlannedMealView();
            String grams = table.getValueAt(0, 1).toString().replace(" g", "");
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
        SearchRecipeOutputData.Recipe roast = new SearchRecipeOutputData.Recipe(
                "Test source", "Roast Salmon", List.of(),
                List.of(new SearchRecipeOutputData.Row("Salmon", 100.0, 200.0, "100 g")),
                200.0, "Roast the salmon.");
        SearchRecipeOutputData.Recipe lemon = new SearchRecipeOutputData.Recipe(
                "Test source", "Lemon Salmon", List.of("Lemon"),
                List.of(new SearchRecipeOutputData.Row("Salmon", 125.0, 250.0, "150 g")),
                250.0, "Serve with lemon.");
        SearchRecipeOutputData.Recipe grilled = new SearchRecipeOutputData.Recipe(
                "Test source", "Grilled Salmon", List.of(),
                List.of(new SearchRecipeOutputData.Row("Salmon", 150.0, null, "150 g")),
                null, "");
        AtomicInteger requests = new AtomicInteger();
        SearchRecipeInputBoundary search = (input, output) -> {
            if (requests.getAndIncrement() == 0) {
                output.prepareSuccessView(new SearchRecipeOutputData(List.of(roast, lemon, grilled)));
            } else {
                output.prepareSuccessView(new SearchRecipeOutputData(List.of(roast)));
            }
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
            find(view[0], JCheckBox.class, checkbox -> checkbox.getText().startsWith("Salmon")).setSelected(true);
            JLabel target = find(view[0], JLabel.class,
                    label -> "Target calories (kcal)".equals(label.getText()));
            ((JTextField) target.getLabelFor()).setText("200");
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
            assertLabel(view[0], "Missing ingredients: Lemon");
            assertEquals("125 g", table.getValueAt(0, 1));
            assertEquals("Serve with lemon.", steps.getText());

            tabs.setSelectedIndex(2);
            assertEquals("150 g", table.getValueAt(0, 1));
            assertEquals("Cooking steps are unavailable for this recipe.", steps.getText());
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
    void searchesSelectedFoodAndShowsMissingIngredientsWithScaledRecipe() throws Exception {
        GenerateMealController controller = controllerWith(service(terms -> {
            assertEquals(List.of("salmon"), terms);
            return List.of(recipe(new SearchRecipeDataAccessInterface.Ingredient("Olive Oil", "10 g", null)));
        }));

        searchAndWait(controller, 200);

        assertTrue(viewModel.getRecipeTitle().contains("Grilled Salmon"));
        assertTrue(viewModel.getMissingIngredients().contains("Missing ingredients: Olive Oil"));
        assertTrue(viewModel.getStatus().contains("Main ingredients: 200 kcal"));
        assertEquals("100 g", viewModel.getRows().get(0).amount);
        assertEquals("5 g", viewModel.getRows().get(1).amount);
    }

    @Test
    void omitsMissingWarningWhenAllIngredientsAreSelected() throws Exception {
        SearchRecipeInteractor search = service(terms -> List.of(recipe()));
        searchAndWait(controllerWith(search), 200);
        assertFalse(viewModel.getMissingIngredients().contains("Missing ingredients:"));
        assertEquals("200", viewModel.getRows().get(0).calories);
    }

    @Test
    void retainsOriginalPortionsWhenNutritionIsUnknown() throws Exception {
        SearchRecipeDataAccessInterface source = gateway("Spoonacular", terms ->
                List.of(recipe(new SearchRecipeDataAccessInterface.Ingredient("Avocado", "50 g", null))));
        SearchRecipeInteractor search = new SearchRecipeInteractor(List.of(source), null);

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
        assertTrue(viewModel.getStatus().contains("Complete nutrition unavailable."));
        assertEquals("200 g", viewModel.getRows().get(0).amount);
        assertEquals("50 g", viewModel.getRows().get(1).amount);
        assertEquals("—", viewModel.getRows().get(1).calories);
        assertNull(viewModel.getRecipes().get(0).dishSnapshot);
        SwingUtilities.invokeAndWait(() -> {
            find(view.get(), JTabbedPane.class, tabs -> true).setSelectedIndex(0);
            assertLabel(view.get(), "Main ingredient nutrition is incomplete.");
            assertFalse(find(view.get(), JButton.class,
                    button -> "Add Dish to Meal Plan".equals(button.getText())).isEnabled());
        });
    }

    @Test
    void labelsUnscaledSeasoningsAndShowsMissingMeasurements() throws Exception {
        SearchRecipeInputBoundary search = (input, output) -> output.prepareSuccessView(
                new SearchRecipeOutputData("Test source", "Seasoned Salmon", List.of("Salt", "Pepper"),
                        List.of(new SearchRecipeOutputData.Row("Salmon", 125.0, 250.0, "100 g"),
                                new SearchRecipeOutputData.Row("Salt", null, null, "a pinch"),
                                new SearchRecipeOutputData.Row("Pepper", null, null, null)), 250.0));

        searchAndWait(controllerWith(search), 250);

        assertEquals("Scaled recipe amounts", viewModel.getTableTitle());
        assertEquals("Seasoned Salmon (Test source)", viewModel.getRecipeTitle());
        assertEquals("Missing ingredients: Salt, Pepper", viewModel.getMissingIngredients());
        assertEquals(3, viewModel.getRows().size());
        assertEquals("125 g", viewModel.getRows().get(0).amount);
        assertEquals("a pinch (original)", viewModel.getRows().get(1).amount);
        assertEquals("—", viewModel.getRows().get(2).amount);
        assertEquals("—", viewModel.getRows().get(2).calories);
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
        SearchRecipeDataAccessInterface.Match match =
                recipe(new SearchRecipeDataAccessInterface.Ingredient("Olive Oil", "10 g", null));
        SearchRecipeInteractor search = service(terms ->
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
        SearchRecipeOutputData.Recipe first = new SearchRecipeOutputData.Recipe(
                "Test source", "First Salmon", List.of(),
                List.of(new SearchRecipeOutputData.Row("Salmon", 100.0, 200.0, "100 g")),
                200.0, "Roast the salmon.");
        SearchRecipeOutputData.Recipe second = new SearchRecipeOutputData.Recipe(
                "Test source", "Second Salmon", List.of("Lemon"),
                List.of(new SearchRecipeOutputData.Row("Salmon", 150.0, null, "150 g")),
                null, "Serve with lemon.");
        AtomicInteger requests = new AtomicInteger();
        GenerateMealController controller = controllerWith((input, output) -> {
            if (requests.getAndIncrement() == 0) {
                output.prepareSuccessView(new SearchRecipeOutputData(List.of(first, second)));
            } else {
                output.prepareFailView("No matches");
            }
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

    private GenerateMealController controllerWith(SearchRecipeInputBoundary search) {
        return controllerWith(search, Runnable::run);
    }

    private GenerateMealController controllerWith(SearchRecipeInputBoundary search, Executor uiExecutor) {
        InMemoryFoodDataAccessObject foodBank = new InMemoryFoodDataAccessObject();
        foodBank.addFood(salmon());
        return new GenerateMealController(new GenerateMealInteractor(
                foodBank,
                new InMemoryMealPlanDataAccessObject(foodBank),
                new GenerateMealPresenter(viewModel, uiExecutor),
                search));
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

    private static SearchRecipeInteractor service(
            Function<List<String>, List<SearchRecipeDataAccessInterface.Match>> find) {
        return new SearchRecipeInteractor(List.of(gateway("TheMealDB", find)), null);
    }

    private static SearchRecipeDataAccessInterface gateway(
            String source, Function<List<String>, List<SearchRecipeDataAccessInterface.Match>> find) {
        return new SearchRecipeDataAccessInterface() {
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

    private static SearchRecipeDataAccessInterface.Match recipe(SearchRecipeDataAccessInterface.Ingredient... extras) {
        List<SearchRecipeDataAccessInterface.Ingredient> ingredients = new ArrayList<>();
        ingredients.add(new SearchRecipeDataAccessInterface.Ingredient("Salmon", "200 g", null));
        ingredients.addAll(List.of(extras));
        return new SearchRecipeDataAccessInterface.Match("123", "Grilled Salmon", 1, List.of(), ingredients);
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
        if (component instanceof Container) {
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
