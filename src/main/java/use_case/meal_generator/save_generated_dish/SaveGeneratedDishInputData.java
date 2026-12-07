package use_case.meal_generator.save_generated_dish;

import entity.NutritionTotals;

import java.time.LocalDate;

/** Identifies the meal-plan destination and generated dish to save. */
public final class SaveGeneratedDishInputData {
    public final LocalDate date;
    public final String mealSlotId;
    public final DishSnapshot dish;
    public final boolean incompleteConfirmed;

    public SaveGeneratedDishInputData(LocalDate date, String mealSlotId, DishSnapshot dish) {
        this(date, mealSlotId, dish, false);
    }

    public SaveGeneratedDishInputData(LocalDate date, String mealSlotId, DishSnapshot dish,
                                      boolean incompleteConfirmed) {
        this.date = date;
        this.mealSlotId = mealSlotId;
        this.dish = dish;
        this.incompleteConfirmed = incompleteConfirmed;
    }

    /** The title, weight, and nutrition of a generated dish at the time it was generated. */
    public static final class DishSnapshot {
        public final String title;
        public final double grams;
        public final NutritionTotals nutrition;
        public final boolean partialWeight;
        public final boolean targetNotApplied;

        public DishSnapshot(String title, double grams, NutritionTotals nutrition) {
            this(title, grams, nutrition, false);
        }

        public DishSnapshot(String title, double grams, NutritionTotals nutrition, boolean partialWeight) {
            this(title, grams, nutrition, partialWeight, false);
        }

        public DishSnapshot(String title, double grams, NutritionTotals nutrition,
                            boolean partialWeight, boolean targetNotApplied) {
            this.title = title;
            this.grams = grams;
            this.nutrition = nutrition;
            this.partialWeight = partialWeight;
            this.targetNotApplied = targetNotApplied;
        }
    }
}
