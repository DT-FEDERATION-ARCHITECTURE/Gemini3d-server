package gemini3d.server.service;

import org.digitaltwin.automaton.model.Automaton;
import org.digitaltwin.automaton.model.Transition;

import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


public class PropertyExtractor {

    /**
     * An extracted property with its parsed components.
     */
    public record Property(
            String id,          // "P1", "P2", ...
            String expression,  // "vitesseTCP >= 0.2"
            String variable,    // "vitesseTCP"
            String operator,    // ">="
            double threshold    // 0.2
    ) {}

    // Matches: variable operator number (e.g., "vitesseTCP >= 0.2")
    private static final Pattern PREDICATE_PATTERN =
            Pattern.compile("(\\w+)\\s*(==|!=|>=|<=|>|<)\\s*(-?[\\d.]+)");

    /**
     * Extract all unique atomic predicates from an automaton's guards.
     */
    public static List<Property> extract(Automaton automaton) {
        // Collect all unique normalized predicates
        Set<String> seen = new LinkedHashSet<>();

        for (Transition t : automaton.getTransitions()) {
            String guard = t.getGuard();
            if (guard == null || guard.isBlank()) continue;

            for (String atom : splitOnAnd(guard)) {
                String normalized = normalize(atom);
                if (!normalized.isEmpty() && PREDICATE_PATTERN.matcher(normalized).find()) {
                    seen.add(normalized);
                }
            }
        }

        // Build Property list with IDs
        List<Property> properties = new ArrayList<>();
        int index = 1;

        for (String expr : seen) {
            Matcher m = PREDICATE_PATTERN.matcher(expr);
            if (m.find()) {
                properties.add(new Property(
                        "P" + index++,
                        expr,
                        m.group(1),
                        m.group(2),
                        Double.parseDouble(m.group(3))
                ));
            }
        }

        return properties;
    }

    /**
     * Split a guard expression on &&.
     */
    private static List<String> splitOnAnd(String guard) {
        List<String> atoms = new ArrayList<>();
        for (String part : guard.split("&&")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) atoms.add(trimmed);
        }
        return atoms;
    }

    /**
     * Normalize whitespace.
     */
    private static String normalize(String predicate) {
        return predicate.replaceAll("\\s+", " ").trim();
    }

    /**
     * Evaluate a property against a measurement.
     *
     * @return true if property holds, false if violated
     */
    public static boolean evaluate(Property property, Map<String, Object> measurement) {
        Object raw = findValue(property.variable(), measurement);
        if (raw == null) return true; // Can't evaluate → assume OK

        double value;
        if (raw instanceof Number) {
            value = ((Number) raw).doubleValue();
        } else {
            try {
                value = Double.parseDouble(raw.toString().replace(',', '.'));
            } catch (NumberFormatException e) {
                return true;
            }
        }

        return switch (property.operator()) {
            case "==" -> Math.abs(value - property.threshold()) < 0.0001;
            case "!=" -> Math.abs(value - property.threshold()) >= 0.0001;
            case ">"  -> value > property.threshold();
            case ">=" -> value >= property.threshold();
            case "<"  -> value < property.threshold();
            case "<=" -> value <= property.threshold();
            default   -> true;
        };
    }

    /**
     * Find value in measurement map (handles space/case differences).
     */
    private static Object findValue(String variable, Map<String, Object> measurement) {
        if (measurement.containsKey(variable)) return measurement.get(variable);

        String stripped = variable.replaceAll("\\s+", "").toLowerCase();
        for (var entry : measurement.entrySet()) {
            if (entry.getKey().replaceAll("\\s+", "").toLowerCase().equals(stripped)) {
                return entry.getValue();
            }
        }
        return null;
    }
}