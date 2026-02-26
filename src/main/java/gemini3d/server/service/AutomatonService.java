package gemini3d.server.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import gemini3d.server.model.MealyProperty;
import gemini3d.server.service.PropertyExtractor.Property;
import org.digitaltwin.automaton.model.Automaton;
import org.digitaltwin.automaton.parser.AutomatonParser;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.*;

@Service
public class AutomatonService {

    private static final Logger log = LoggerFactory.getLogger(AutomatonService.class);
    private final ObjectMapper objectMapper = new ObjectMapper();

    private volatile Automaton currentAutomaton;
    private volatile List<Property> extractedProperties = List.of();

    public Automaton loadFromJson(Map<String, Object> rawJson) throws Exception {
        String jsonString = objectMapper.writeValueAsString(rawJson)
                .replace("\"real\"", "\"float\"");
        Automaton automaton = AutomatonParser.parse(jsonString);

        this.currentAutomaton = automaton;

        // Extract unique predicates → properties
        extractedProperties = PropertyExtractor.extract(automaton);

        log.info("Automaton loaded: '{}' — {} states, {} transitions, {} properties",
                automaton.getName(),
                automaton.getSpace().getStates().size(),
                automaton.getTransitions().size(),
                extractedProperties.size());

        for (Property p : extractedProperties) {
            log.info("  {}: {}", p.id(), p.expression());
        }

        return automaton;
    }

    public Optional<Automaton> getCurrent() {
        return Optional.ofNullable(currentAutomaton);
    }

    public boolean isLoaded() {
        return currentAutomaton != null;
    }

    public List<Property> getExtractedProperties() {
        return extractedProperties;
    }

    /**
     * Creates fresh Mealy instances for a new inclusion run.
     */
    public List<MealyProperty> createFreshMealyProperties() {
        List<MealyProperty> fresh = new ArrayList<>();
        for (Property p : extractedProperties) {
            fresh.add(new MealyProperty(p));
        }
        return fresh;
    }

    public void clear() {
        this.currentAutomaton = null;
        this.extractedProperties = List.of();
    }
}