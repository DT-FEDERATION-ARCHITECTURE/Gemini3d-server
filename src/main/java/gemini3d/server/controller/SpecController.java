package gemini3d.server.controller;

import gemini3d.server.service.AutomatonService;
import gemini3d.server.service.PropertyExtractor.Property;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.digitaltwin.automaton.model.Automaton;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/spec")
@Tag(name = "Spec Automata", description = "Global automaton + Mealy property monitors")
public class SpecController {

    private final AutomatonService automatonService;

    public SpecController(AutomatonService automatonService) {
        this.automatonService = automatonService;
    }

    @GetMapping("/automata")
    @Operation(summary = "List all spec automata",
            description = "Returns global automaton + all Mealy property monitors. "
                    + "Click one in the frontend → renders on canvas.")
    public ResponseEntity<Map<String, Object>> listAutomata() {
        if (!automatonService.isLoaded()) {
            return ResponseEntity.ok(Map.of("loaded", false, "automata", List.of()));
        }

        Automaton automaton = automatonService.getCurrent().get();
        List<Property> properties = automatonService.getExtractedProperties();

        // Global entry
        Map<String, Object> global = new LinkedHashMap<>();
        global.put("id", "global");
        global.put("type", "global");
        global.put("name", automaton.getName());
        global.put("states", automaton.getSpace().getStates().size());
        global.put("transitions", automaton.getTransitions().size());

        // All automata: global first, then Mealy
        List<Map<String, Object>> all = new ArrayList<>();
        all.add(global);

        for (Property p : properties) {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("id", p.id());
            entry.put("type", "mealy");
            entry.put("name", p.expression());
            entry.put("variable", p.variable());
            entry.put("operator", p.operator());
            entry.put("threshold", p.threshold());
            entry.put("states", 2);
            entry.put("transitions", 2);
            all.add(entry);
        }

        return ResponseEntity.ok(Map.of(
                "loaded", true,
                "automata", all,
                "globalName", automaton.getName(),
                "propertyCount", properties.size()
        ));
    }

    @GetMapping("/automata/{id}")
    @Operation(summary = "Get automaton by ID for canvas rendering",
            description = "id='global' → full automaton. id='P1','P2'... → 2-state Mealy.")
    public ResponseEntity<Map<String, Object>> getAutomaton(@PathVariable String id) {
        if (!automatonService.isLoaded()) {
            return ResponseEntity.notFound().build();
        }

        if ("global".equals(id)) {
            return ResponseEntity.ok(buildGlobalResponse(automatonService.getCurrent().get()));
        }

        for (Property p : automatonService.getExtractedProperties()) {
            if (p.id().equals(id)) {
                return ResponseEntity.ok(buildMealyResponse(p));
            }
        }

        return ResponseEntity.notFound().build();
    }

    // ── Global automaton for canvas ──

    private Map<String, Object> buildGlobalResponse(Automaton a) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", "global");
        result.put("type", "global");
        result.put("name", a.getName());

        String initialState = a.getInitial().getState();
        List<Map<String, Object>> states = new ArrayList<>();
        for (String s : a.getSpace().getStates()) {
            states.add(Map.of("name", s, "isInitial", s.equals(initialState)));
        }
        result.put("states", states);

        List<Map<String, Object>> transitions = new ArrayList<>();
        for (var t : a.getTransitions()) {
            transitions.add(Map.of(
                    "name", t.getName(),
                    "from", t.getFrom(),
                    "to", t.getTo(),
                    "guard", t.getGuard() != null ? t.getGuard() : "",
                    "action", t.getAction() != null ? t.getAction() : ""));
        }
        result.put("transitions", transitions);

        return result;
    }

    // ── Mealy 2-state automaton for canvas ──
    //
    //      ┌──[property holds]──┐
    //      ▼                    │
    //   ●→[TRUE] ──[violated]──→ [FALSE]
    //

    private Map<String, Object> buildMealyResponse(Property p) {
        String negated = negate(p.operator(), p.variable(), p.threshold());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", p.id());
        result.put("type", "mealy");
        result.put("name", p.expression());

        result.put("states", List.of(
                Map.of("name", "TRUE", "isInitial", true),
                Map.of("name", "FALSE", "isInitial", false)
        ));

        result.put("transitions", List.of(
                Map.of("name", "holds", "from", "TRUE", "to", "TRUE",
                        "guard", p.expression(), "action", ""),
                Map.of("name", "violated", "from", "TRUE", "to", "FALSE",
                        "guard", negated, "action", "")
        ));

        return result;
    }

    private String negate(String op, String variable, double threshold) {
        String negOp = switch (op) {
            case "==" -> "!=";
            case "!=" -> "==";
            case ">"  -> "<=";
            case ">=" -> "<";
            case "<"  -> ">=";
            case "<=" -> ">";
            default   -> "!=";
        };
        return variable + " " + negOp + " " + threshold;
    }
}