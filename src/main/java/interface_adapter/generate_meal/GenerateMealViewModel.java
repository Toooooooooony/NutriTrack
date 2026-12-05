package interface_adapter.generate_meal;

import java.beans.PropertyChangeListener;
import java.beans.PropertyChangeSupport;
import java.util.List;
import use_case.meal_generator.generate_meal.GenerateMealInputData.DishSnapshot;
import use_case.meal_generator.generate_meal.GenerateMealOutputData;

/** Stores display-ready ingredient choices, recipe candidates, and search status. */
public final class GenerateMealViewModel {
    private final PropertyChangeSupport changes = new PropertyChangeSupport(this);
    private List<Ingredient> ingredients = List.of();
    private List<Recipe> recipes = List.of();
    private String searchMessage = "";

    public List<Ingredient> getIngredients() {
        return ingredients;
    }

    void setIngredients(List<Ingredient> ingredients) {
        this.ingredients = List.copyOf(ingredients);
    }

    public List<Recipe> getRecipes() {
        return recipes;
    }

    public String getSearchMessage() {
        return searchMessage;
    }

    // Keep the single-recipe view working until it is converted to tabs.
    public String getTableTitle() {
        return recipes.isEmpty() ? "Generated portions" : recipes.get(0).tableTitle;
    }

    public String getStatus() {
        return recipes.isEmpty() ? searchMessage : recipes.get(0).summary;
    }

    public String getRecipeTitle() {
        return recipes.isEmpty() ? "" : recipes.get(0).title;
    }

    public String getMissingIngredients() {
        return recipes.isEmpty() ? "" : recipes.get(0).missingIngredients;
    }

    public List<Row> getRows() {
        return recipes.isEmpty() ? List.of() : recipes.get(0).rows;
    }

    public void addResultListener(PropertyChangeListener listener) {
        changes.addPropertyChangeListener("result", listener);
    }

    void setResult(List<Recipe> recipes, String searchMessage) {
        this.recipes = List.copyOf(recipes);
        this.searchMessage = searchMessage;
        changes.firePropertyChange("result", null, this);
    }

    public void addMealSlotChoicesListener(PropertyChangeListener listener) {
        changes.addPropertyChangeListener("mealSlotChoices", listener);
    }

    void publishMealSlotChoices(GenerateMealOutputData.MealSlotChoices choices) {
        changes.firePropertyChange("mealSlotChoices", null, choices);
    }

    public void addSaveResultListener(PropertyChangeListener listener) {
        changes.addPropertyChangeListener("saveResult", listener);
    }

    void publishSaveResult(GenerateMealOutputData.SaveResult result) {
        changes.firePropertyChange("saveResult", null, result);
    }

    /** Display data for one recipe tab. */
    public static final class Recipe {
        public final List<String> dishPreview;
        public final DishSnapshot dishSnapshot;
        public final String saveUnavailableReason;
        public final String tabTitle;
        public final String title;
        public final String tableTitle;
        public final String summary;
        public final String missingIngredients;
        public final List<Row> rows;
        public final String instructions;

        Recipe(String tabTitle, String title, String tableTitle, String summary,
               String missingIngredients, List<Row> rows, String instructions,
               List<String> dishPreview, DishSnapshot dishSnapshot, String saveUnavailableReason) {
            this.tabTitle = tabTitle;
            this.title = title;
            this.tableTitle = tableTitle;
            this.summary = summary;
            this.missingIngredients = missingIngredients;
            this.rows = List.copyOf(rows);
            this.instructions = instructions;
            this.dishPreview = List.copyOf(dishPreview);
            this.dishSnapshot = dishSnapshot;
            this.saveUnavailableReason = saveUnavailableReason;
        }
    }

    public static final class Ingredient {
        private final String foodId;
        private final String label;

        Ingredient(String foodId, String label) {
            this.foodId = foodId;
            this.label = label;
        }

        public String getFoodId() {
            return foodId;
        }

        public String getLabel() {
            return label;
        }
    }

    public static final class Row {
        public final String ingredient;
        public final String amount;
        public final String calories;
        public final String protein;
        public final String carbs;
        public final String fat;

        Row(String ingredient, String amount, String calories, String protein, String carbs, String fat) {
            this.ingredient = ingredient;
            this.amount = amount;
            this.calories = calories;
            this.protein = protein;
            this.carbs = carbs;
            this.fat = fat;
        }
    }
}
