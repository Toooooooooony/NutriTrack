package app;

import data_access.DailySummaryDataAccessObject;
import data_access.InMemoryFoodDataAccessObject;
import data_access.InMemoryMealPlanDataAccessObject;
import data_access.external.SpoonacularRecipeClient;
import data_access.external.TheMealDbClient;
import data_access.external.USDAFoodDataAccessObject;

import interface_adapter.food_bank.add_food.AddFoodController;
import interface_adapter.food_bank.add_food.AddFoodPresenter;
import interface_adapter.food_bank.add_food.AddFoodViewModel;

import interface_adapter.daily_summary.DailySummaryController;
import interface_adapter.daily_summary.DailySummaryPresenter;
import interface_adapter.daily_summary.DailySummaryViewModel;
import interface_adapter.edit_meal_slot.AddMealSlotController;
import interface_adapter.edit_meal_slot.RemoveMealSlotController;
import interface_adapter.edit_meal_slot.MealSlotEditPresenter;
import interface_adapter.edit_meal_slot.MealSlotEditViewModel;

import interface_adapter.food_bank.delete_food.DeleteFoodController;
import interface_adapter.food_bank.delete_food.DeleteFoodPresenter;
import interface_adapter.food_bank.delete_food.DeleteFoodViewModel;

import interface_adapter.food_bank.edit_food.EditFoodController;
import interface_adapter.food_bank.edit_food.EditFoodPresenter;
import interface_adapter.food_bank.edit_food.EditFoodViewModel;

import interface_adapter.edit_planned_meal.ChangePlannedPortionController;
import interface_adapter.edit_planned_meal.ChangePlannedPortionPresenter;
import interface_adapter.edit_planned_meal.RemovePlannedPortionController;
import interface_adapter.edit_planned_meal.RemovePlannedPortionPresenter;
import interface_adapter.edit_planned_meal.SwapPlannedMealsController;
import interface_adapter.edit_planned_meal.SwapPlannedMealsPresenter;
import interface_adapter.generate_meal.GenerateMealController;
import interface_adapter.generate_meal.GenerateMealPresenter;
import interface_adapter.generate_meal.GenerateMealViewModel;

import interface_adapter.food_bank.import_food.ImportFoodController;
import interface_adapter.food_bank.import_food.ImportFoodPresenter;
import interface_adapter.food_bank.import_food.ImportFoodViewModel;

import interface_adapter.meal_planning.AddPlannedMealController;
import interface_adapter.meal_planning.AddPlannedMealPresenter;
import interface_adapter.meal_planning.AddPlannedMealViewModel;
import interface_adapter.meal_planning.CreatePlanController;
import interface_adapter.meal_planning.CreatePlanPresenter;
import interface_adapter.meal_planning.CreatePlanViewModel;

import interface_adapter.food_bank.search_food.SearchFoodController;
import interface_adapter.food_bank.search_food.SearchFoodPresenter;
import interface_adapter.food_bank.search_food.SearchFoodViewModel;

import interface_adapter.food_bank.view_food_bank.ViewFoodBankController;
import interface_adapter.food_bank.view_food_bank.ViewFoodBankPresenter;
import interface_adapter.food_bank.view_food_bank.ViewFoodBankViewModel;

import use_case.food_bank.add_food.AddFoodInputBoundary;
import use_case.food_bank.add_food.AddFoodInteractor;
import use_case.food_bank.add_food.AddFoodOutputBoundary;

import use_case.daily_summary.DailySummaryDataAccessInterface;
import use_case.daily_summary.DailySummaryInputBoundary;
import use_case.daily_summary.DailySummaryInteractor;
import use_case.daily_summary.DailySummaryOutputBoundary;

import use_case.food_bank.delete_food.DeleteFoodInputBoundary;
import use_case.food_bank.delete_food.DeleteFoodInteractor;
import use_case.food_bank.delete_food.DeleteFoodOutputBoundary;

import use_case.food_bank.edit_food.EditFoodInputBoundary;
import use_case.food_bank.edit_food.EditFoodInteractor;
import use_case.food_bank.edit_food.EditFoodOutputBoundary;
import use_case.meal_generator.generate_meal.GenerateMealInputBoundary;
import use_case.meal_generator.generate_meal.GenerateMealInteractor;
import use_case.meal_generator.generate_meal.GenerateMealOutputBoundary;
import use_case.meal_generator.search_recipe.SearchRecipeDataAccessInterface;
import use_case.meal_generator.search_recipe.SearchRecipeInputBoundary;
import use_case.meal_generator.search_recipe.SearchRecipeInteractor;

import use_case.food_bank.import_food.ExternalFoodDataAccessInterface;
import use_case.food_bank.import_food.ImportFoodInputBoundary;
import use_case.food_bank.import_food.ImportFoodInteractor;
import use_case.food_bank.import_food.ImportFoodOutputBoundary;

import use_case.food_bank.search_food.SearchFoodInputBoundary;
import use_case.food_bank.search_food.SearchFoodInteractor;
import use_case.food_bank.search_food.SearchFoodOutputBoundary;

import use_case.edit_meal.change.ChangePlannedPortionInputBoundary;
import use_case.edit_meal.change.ChangePlannedPortionInteractor;
import use_case.edit_meal.change.ChangePlannedPortionOutputBoundary;

import use_case.edit_meal.add.AddPlannedMealInputBoundary;
import use_case.edit_meal.add.AddPlannedMealInteractor;
import use_case.edit_meal.add.AddPlannedMealOutputBoundary;

import use_case.edit_meal.remove.RemovePlannedPortionInputBoundary;
import use_case.edit_meal.remove.RemovePlannedPortionInteractor;
import use_case.edit_meal.remove.RemovePlannedPortionOutputBoundary;

import use_case.edit_meal.swap.SwapPlannedMealsInputBoundary;
import use_case.edit_meal.swap.SwapPlannedMealsInteractor;
import use_case.edit_meal.slot.AddMealSlotInteractor;
import use_case.edit_meal.slot.RemoveMealSlotInteractor;

import use_case.create_plan.CreatePlanInputBoundary;
import use_case.create_plan.CreatePlanInteractor;
import use_case.create_plan.CreatePlanOutputBoundary;

import use_case.food_bank.view_food_bank.ViewFoodBankInputBoundary;
import use_case.food_bank.view_food_bank.ViewFoodBankInteractor;
import use_case.food_bank.view_food_bank.ViewFoodBankOutputBoundary;

import view.AddPlannedMealView;
import view.CreatePlanView;
import view.DailySummaryView;
import view.food_bank.FoodBankView;
import view.food_bank.ImportFoodDialog;
import view.GenerateMealView;

import javax.swing.SwingUtilities;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;

/**
 * Application builder for NutriTrack.
 *
 * <p>Constructs and connects the controllers, interactors,
 * presenters, view models, and data access implementations
 * required by the application's views.</p>
 *
 * <p>All food-management use cases share the same food data
 * access object while depending on their respective
 * data access interfaces.</p>
 *
 * <p>This class belongs to the outer application layer
 * and is responsible for dependency construction.</p>
 */
public class AppBuilder {

    /** Shared food repository for food-management use cases. */
    private final InMemoryFoodDataAccessObject foodDataAccess;

    /** Shared repository for meal-planning use cases. */
    private final InMemoryMealPlanDataAccessObject mealPlanDataAccess;

    /**
     * Constructs the application builder and repositories.
     */
    public AppBuilder() {
        this(new InMemoryFoodDataAccessObject());
    }

    /** Constructs the application builder with the supplied shared food repository. */
    public AppBuilder(InMemoryFoodDataAccessObject foodDataAccess) {
        this.foodDataAccess = foodDataAccess;
        this.mealPlanDataAccess = new InMemoryMealPlanDataAccessObject(foodDataAccess);
    }

    /**
     * Builds the unified Food Bank view.
     *
     * <p>Connects View Food Bank, Search Food, Add Food,
     * Edit Food, Delete Food, and Import Food to the same screen.</p>
     *
     * <p>Each use case has its own controller, interactor,
     * presenter, and view model. The local food interactors access
     * the same underlying food repository through their
     * respective data access interfaces. Import Food uses a separate
     * external USDA data access interface.</p>
     *
     * <p>Add Food and Edit Food use modal dialogs,
     * while Delete Food uses a confirmation dialog.</p>
     *
     * @return configured Food Bank view
     */
    public FoodBankView buildFoodBankView() {
        String apiKey = System.getenv("USDA_API_KEY");
        boolean importFoodAvailable =
                apiKey != null && !apiKey.trim().isEmpty();
        ExternalFoodDataAccessInterface externalFoodDataAccess = importFoodAvailable
                ? new USDAFoodDataAccessObject(apiKey)
                : query -> {
                    throw new IOException(
                            "USDA FoodData Central API key is not configured.");
                };

        return buildFoodBankView(externalFoodDataAccess, importFoodAvailable);
    }

    FoodBankView buildFoodBankView(ExternalFoodDataAccessInterface externalFoodDataAccess,
                                   boolean importFoodAvailable) {
        // View Food Bank dependencies.
        ViewFoodBankViewModel viewFoodBankViewModel =
                new ViewFoodBankViewModel();

        ViewFoodBankOutputBoundary viewFoodBankPresenter =
                new ViewFoodBankPresenter(viewFoodBankViewModel);

        ViewFoodBankInputBoundary viewFoodBankInteractor =
                new ViewFoodBankInteractor(
                        foodDataAccess,
                        viewFoodBankPresenter);

        ViewFoodBankController viewFoodBankController =
                new ViewFoodBankController(viewFoodBankInteractor);

        // Search Food dependencies.
        SearchFoodViewModel searchFoodViewModel =
                new SearchFoodViewModel();

        SearchFoodOutputBoundary searchFoodPresenter =
                new SearchFoodPresenter(searchFoodViewModel);

        SearchFoodInputBoundary searchFoodInteractor =
                new SearchFoodInteractor(
                        foodDataAccess,
                        searchFoodPresenter);

        SearchFoodController searchFoodController =
                new SearchFoodController(searchFoodInteractor);

        // Add Food dependencies.
        AddFoodViewModel addFoodViewModel =
                new AddFoodViewModel();

        AddFoodOutputBoundary addFoodPresenter =
                new AddFoodPresenter(addFoodViewModel);

        AddFoodInputBoundary addFoodInteractor =
                new AddFoodInteractor(
                        foodDataAccess,
                        addFoodPresenter);

        AddFoodController addFoodController =
                new AddFoodController(addFoodInteractor);

        // Edit Food dependencies.
        EditFoodViewModel editFoodViewModel =
                new EditFoodViewModel();

        EditFoodOutputBoundary editFoodPresenter =
                new EditFoodPresenter(editFoodViewModel);

        EditFoodInputBoundary editFoodInteractor =
                new EditFoodInteractor(
                        foodDataAccess,
                        editFoodPresenter);

        EditFoodController editFoodController =
                new EditFoodController(editFoodInteractor);

        // Delete Food dependencies.
        DeleteFoodViewModel deleteFoodViewModel =
                new DeleteFoodViewModel();

        DeleteFoodOutputBoundary deleteFoodPresenter =
                new DeleteFoodPresenter(deleteFoodViewModel);

        DeleteFoodInputBoundary deleteFoodInteractor =
                new DeleteFoodInteractor(
                        foodDataAccess,
                        deleteFoodPresenter);

        DeleteFoodController deleteFoodController =
                new DeleteFoodController(deleteFoodInteractor);

        // All food-management use cases share the Food Bank screen.
        return new FoodBankView(
                viewFoodBankController,
                viewFoodBankViewModel,
                searchFoodController,
                searchFoodViewModel,
                addFoodController,
                addFoodViewModel,
                editFoodController,
                editFoodViewModel,
                deleteFoodController,
                deleteFoodViewModel,
                owner -> {
                    ImportFoodViewModel importViewModel = new ImportFoodViewModel();
                    ImportFoodOutputBoundary importPresenter =
                            new ImportFoodPresenter(importViewModel);
                    ImportFoodInputBoundary importInteractor =
                            new ImportFoodInteractor(externalFoodDataAccess, importPresenter);
                    ImportFoodController importController =
                            new ImportFoodController(importInteractor);
                    return new ImportFoodDialog(owner, importController, importViewModel,
                            addFoodController, addFoodViewModel);
                },
                importFoodAvailable);
    }

    /** Builds the Meal Generator with TheMealDB and optionally Spoonacular. */
    public GenerateMealView buildGenerateMealView() {
        String spoonacularKey = System.getenv("SPOONACULAR_API_KEY");
        SpoonacularRecipeClient spoonacular = spoonacularKey == null || spoonacularKey.isBlank()
                ? null : new SpoonacularRecipeClient(spoonacularKey);
        List<SearchRecipeDataAccessInterface> gateways = new ArrayList<>();
        try {
            gateways.add(new TheMealDbClient(System.getenv("THEMEALDB_API_KEY")));
        } catch (IllegalArgumentException exception) {
            System.err.println("Invalid TheMealDB key format. Using the development key.");
            gateways.add(new TheMealDbClient(null));
        }
        if (spoonacular != null) {
            gateways.add(spoonacular);
        }
        return buildGenerateMealView(new SearchRecipeInteractor(gateways, spoonacular));
    }

    /** Builds Meal Generator with the supplied recipe search and the shared Food Bank. */
    public GenerateMealView buildGenerateMealView(SearchRecipeInputBoundary recipeSearch) {
        GenerateMealViewModel viewModel = new GenerateMealViewModel();
        Executor uiExecutor = task -> {
            if (SwingUtilities.isEventDispatchThread()) {
                task.run();
            } else {
                SwingUtilities.invokeLater(task);
            }
        };
        GenerateMealOutputBoundary presenter = new GenerateMealPresenter(viewModel, uiExecutor);
        GenerateMealInputBoundary interactor =
                new GenerateMealInteractor(foodDataAccess, mealPlanDataAccess, presenter, recipeSearch);
        GenerateMealController controller = new GenerateMealController(interactor);
        return new GenerateMealView(controller, viewModel);
    }

    /**
     * Builds the Create Plan view and its dependencies.
     *
     * @return configured Create Plan view
     */
    public CreatePlanView buildCreatePlanView() {
        CreatePlanViewModel viewModel =
                new CreatePlanViewModel();

        CreatePlanOutputBoundary presenter =
                new CreatePlanPresenter(viewModel);

        CreatePlanInputBoundary interactor =
                new CreatePlanInteractor(
                        mealPlanDataAccess,
                        presenter);

        CreatePlanController controller =
                new CreatePlanController(interactor);

        return new CreatePlanView(controller, viewModel);
    }

    /**
     * Builds the Add Planned Meal view and its dependencies.
     *
     * @return configured Add Planned Meal view
     */
    public AddPlannedMealView buildAddPlannedMealView() {
        AddPlannedMealViewModel viewModel =
                new AddPlannedMealViewModel();

        AddPlannedMealOutputBoundary presenter =
                new AddPlannedMealPresenter(viewModel);

        AddPlannedMealInputBoundary interactor =
                new AddPlannedMealInteractor(
                        mealPlanDataAccess,
                        presenter);

        AddPlannedMealController controller =
                new AddPlannedMealController(interactor);

        ChangePlannedPortionOutputBoundary changePresenter =
                new ChangePlannedPortionPresenter(viewModel);

        ChangePlannedPortionInputBoundary changeInteractor =
                new ChangePlannedPortionInteractor(
                        mealPlanDataAccess, changePresenter);

        ChangePlannedPortionController changeController =
                new ChangePlannedPortionController(changeInteractor);

        RemovePlannedPortionOutputBoundary removePresenter =
                new RemovePlannedPortionPresenter(viewModel);

        RemovePlannedPortionInputBoundary removeInteractor =
                new RemovePlannedPortionInteractor(
                        mealPlanDataAccess, removePresenter);

        RemovePlannedPortionController removeController =
                new RemovePlannedPortionController(removeInteractor);

        SwapPlannedMealsPresenter swapPresenter =
                new SwapPlannedMealsPresenter(viewModel);

        SwapPlannedMealsInputBoundary swapInteractor =
                new SwapPlannedMealsInteractor(
                        mealPlanDataAccess, swapPresenter);

        SwapPlannedMealsController swapController =
                new SwapPlannedMealsController(swapInteractor);

        return new AddPlannedMealView(
                controller, changeController, removeController,
                swapController, viewModel);
    }

    /**
     * Builds the Daily Summary view and its dependencies.
     *
     * @return configured Daily Summary view
     */
    public DailySummaryView buildDailySummaryView() {

        DailySummaryViewModel viewModel =
                new DailySummaryViewModel();

        DailySummaryOutputBoundary presenter =
                new DailySummaryPresenter(viewModel);

        DailySummaryDataAccessInterface dataAccess =
                new DailySummaryDataAccessObject(mealPlanDataAccess);

        DailySummaryInputBoundary interactor =
                new DailySummaryInteractor(dataAccess, presenter);

        DailySummaryController controller =
                new DailySummaryController(interactor);

        DailySummaryView summaryView = new DailySummaryView(controller, viewModel);

        CreatePlanViewModel createViewModel = new CreatePlanViewModel();
        CreatePlanController createController = new CreatePlanController(
                new CreatePlanInteractor(mealPlanDataAccess,
                        new CreatePlanPresenter(createViewModel)));

        MealSlotEditViewModel slotViewModel = new MealSlotEditViewModel();
        MealSlotEditPresenter slotPresenter = new MealSlotEditPresenter(slotViewModel);
        AddMealSlotController addSlotController = new AddMealSlotController(
                new AddMealSlotInteractor(mealPlanDataAccess, slotPresenter));
        RemoveMealSlotController removeSlotController = new RemoveMealSlotController(
                new RemoveMealSlotInteractor(mealPlanDataAccess, slotPresenter));

        summaryView.configurePlannedMealSlots(createController, createViewModel,
                addSlotController, removeSlotController, slotViewModel);

        AddPlannedMealViewModel addFoodViewModel = new AddPlannedMealViewModel();
        AddPlannedMealController addFoodController = new AddPlannedMealController(
                new AddPlannedMealInteractor(mealPlanDataAccess,
                        new AddPlannedMealPresenter(addFoodViewModel)));
        summaryView.configurePlannedFoodAdding(addFoodController, addFoodViewModel);

        RemovePlannedPortionController removeFoodController = new RemovePlannedPortionController(
                new RemovePlannedPortionInteractor(mealPlanDataAccess,
                        new RemovePlannedPortionPresenter(addFoodViewModel)));
        summaryView.configurePlannedFoodRemoval(removeFoodController, addFoodViewModel);
        return summaryView;
    }
}
