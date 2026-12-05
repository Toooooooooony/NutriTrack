package interface_adapter.generate_meal;

import use_case.meal_generator.generate_meal.GenerateMealInputBoundary;
import use_case.meal_generator.generate_meal.GenerateMealInputData;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.time.LocalDate;

/** Converts view actions into calls to the Meal Generator input boundary. */
public final class GenerateMealController {
    private final GenerateMealInputBoundary useCase;

    public GenerateMealController(GenerateMealInputBoundary useCase) {
        this.useCase = useCase;
    }

    public void loadIngredients() {
        useCase.loadIngredients();
    }

    public void loadMealSlots(LocalDate date) {
        useCase.loadMealSlots(date);
    }

    public void saveDish(LocalDate date, String mealSlotId, GenerateMealInputData.DishSnapshot dish) {
        useCase.saveDish(new GenerateMealInputData.SaveDish(date, mealSlotId, dish));
    }

    public void searchRecipes(List<String> foodIds, double targetCalories)
            throws InterruptedException {
        searchRecipes(foodIds, targetCalories, () -> true);
    }

    public void searchRecipes(List<String> foodIds, double targetCalories, BooleanSupplier isCurrent)
            throws InterruptedException {
        useCase.execute(new GenerateMealInputData(foodIds, targetCalories), isCurrent);
    }
}
