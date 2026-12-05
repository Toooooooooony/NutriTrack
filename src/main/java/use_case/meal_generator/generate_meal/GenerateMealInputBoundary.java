package use_case.meal_generator.generate_meal;
import java.time.LocalDate;
import java.util.function.BooleanSupplier;

/** Exposes the operations for loading ingredient choices and generating a recipe. */
public interface GenerateMealInputBoundary {
    void loadIngredients();
    void loadMealSlots(LocalDate date);
    void saveDish(GenerateMealInputData.SaveDish input);

    default void execute(GenerateMealInputData inputData) throws InterruptedException {
        execute(inputData, () -> true);
    }

    void execute(GenerateMealInputData inputData, BooleanSupplier isCurrent) throws InterruptedException;
}
