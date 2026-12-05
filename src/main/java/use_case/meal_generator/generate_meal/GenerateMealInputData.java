package use_case.meal_generator.generate_meal;
import entity.NutritionTotals;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/** Carries the selected food IDs and calorie target for one request. */
public final class GenerateMealInputData {
    private final List<String> foodIds;
    private final double targetCalories;

    public GenerateMealInputData(List<String> foodIds, double targetCalories) {
        this.foodIds = foodIds == null ? null
                : Collections.unmodifiableList(new ArrayList<>(foodIds));
        this.targetCalories = targetCalories;
    }

    public List<String> getFoodIds() {
        return foodIds;
    }

    public double getTargetCalories() {
        return targetCalories;
    }
    public static final class SaveDish {
        public final LocalDate date;
        public final String mealSlotId;
        public final DishSnapshot dish;

        public SaveDish(LocalDate date, String mealSlotId, DishSnapshot dish) {
            this.date = date;
            this.mealSlotId = mealSlotId;
            this.dish = dish;
        }
    }

    public static final class DishSnapshot {
        public final String title;
        public final double grams;
        public final NutritionTotals nutrition;

        public DishSnapshot(String title, double grams, NutritionTotals nutrition) {
            this.title = title;
            this.grams = grams;
            this.nutrition = nutrition;
        }
    }
}
