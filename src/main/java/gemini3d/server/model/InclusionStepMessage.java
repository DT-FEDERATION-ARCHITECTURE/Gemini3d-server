package gemini3d.server.model;

import java.util.List;
import java.util.Map;

/**
 * WebSocket message pushed for each inclusion step.
 *
 * Now includes:
 * - confidence: per-variable % (100 for now, sensor uncertainty later)
 * - propertyStates: Mealy property statuses (TRUE / FALSE)
 */
public record InclusionStepMessage(
        String type,                            // "step", "finished", "error"
        int step,
        Map<String, Object> measurement,
        Map<String, Integer> confidence,        // NEW
        String previousState,
        String currentState,
        String firedTransition,
        List<String> enabledTransitions,
        String verdict,
        String reason,
        Map<String, Object> valuation,
        int possibleConfigs,
        Map<String, String> propertyStates      // NEW: "P1:expr" → "TRUE"/"FALSE"
) {

    public static InclusionStepMessage ok(int step, Map<String, Object> measurement,
                                          Map<String, Integer> confidence,
                                          String prevState, String curState,
                                          String fired, List<String> enabled,
                                          Map<String, Object> valuation, int configs,
                                          Map<String, String> propertyStates) {
        return new InclusionStepMessage("step", step, measurement, confidence,
                prevState, curState, fired, enabled, "OK", null,
                valuation, configs, propertyStates);
    }

    public static InclusionStepMessage fail(int step, Map<String, Object> measurement,
                                            Map<String, Integer> confidence,
                                            String prevState, String reason,
                                            Map<String, Object> valuation, int configs,
                                            Map<String, String> propertyStates) {
        return new InclusionStepMessage("step", step, measurement, confidence,
                prevState, prevState, null, List.of(), "FAIL", reason,
                valuation, configs, propertyStates);
    }

    public static InclusionStepMessage finished(int totalSteps, int ok, int fail,
                                                Map<String, String> propertyStates) {
        String verdict = fail == 0 ? "CONFORMS" : "VIOLATIONS_DETECTED";
        return new InclusionStepMessage("finished", totalSteps, Map.of(), Map.of(),
                null, null, null, List.of(), verdict,
                fail > 0 ? fail + " failures" : null,
                Map.of("ok", ok, "fail", fail), 0, propertyStates);
    }

    public static InclusionStepMessage error(String reason) {
        return new InclusionStepMessage("error", 0, Map.of(), Map.of(),
                null, null, null, List.of(), "ERROR", reason,
                Map.of(), 0, Map.of());
    }
}