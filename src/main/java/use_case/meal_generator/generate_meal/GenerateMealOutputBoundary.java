package use_case.meal_generator.generate_meal;

import java.util.function.BooleanSupplier;

/** Defines how the use case reports ingredient choices, recipe results, and failures. */
public interface GenerateMealOutputBoundary {
    void prepareIngredientChoices(GenerateMealOutputData.IngredientChoices choices);

    void prepareSuccessView(GenerateMealOutputData result, BooleanSupplier isCurrent);

    void prepareFailView(RecipeFailureReason reason, BooleanSupplier isCurrent);
    void prepareMealSlotChoices(GenerateMealOutputData.MealSlotChoices choices);

    void prepareSaveResult(GenerateMealOutputData.SaveResult result);
    enum RecipeFailureReason {
        INVALID_REQUEST,
        INVALID_INGREDIENT_SELECTION,
        INVALID_TARGET,
        STALE_FOOD_SELECTION,
        SEARCH_FAILED
    }
}
