package gemini3d.server.model;

import gemini3d.server.service.PropertyExtractor;
import gemini3d.server.service.PropertyExtractor.Property;

import java.util.Map;


public class MealyProperty {

    private final Property property;
    private boolean satisfied;      // true = TRUE state, false = FALSE (trap)
    private int violatedAtStep;     // -1 = never violated

    public MealyProperty(Property property) {
        this.property = property;
        this.satisfied = true;
        this.violatedAtStep = -1;
    }

    /**
     * Evaluate this property for one step.
     * If already FALSE (trapped), does nothing.
     */
    public void evaluate(Map<String, Object> measurement, int stepNumber) {
        if (!satisfied) return; // Already trapped

        boolean holds = PropertyExtractor.evaluate(property, measurement);
        if (!holds) {
            satisfied = false;
            violatedAtStep = stepNumber;
        }
    }

    /**
     * Reset for a new run.
     */
    public void reset() {
        satisfied = true;
        violatedAtStep = -1;
    }

    // --- Getters ---

    public Property getProperty()      { return property; }
    public String getId()              { return property.id(); }
    public String getExpression()      { return property.expression(); }
    public boolean isSatisfied()       { return satisfied; }
    public int getViolatedAtStep()     { return violatedAtStep; }
    public String getStatus()          { return satisfied ? "TRUE" : "FALSE"; }

    public Map<String, Object> toMap() {
        return Map.of(
                "id", property.id(),
                "expression", property.expression(),
                "variable", property.variable(),
                "operator", property.operator(),
                "threshold", property.threshold(),
                "status", getStatus(),
                "satisfied", satisfied,
                "violatedAtStep", violatedAtStep
        );
    }
}