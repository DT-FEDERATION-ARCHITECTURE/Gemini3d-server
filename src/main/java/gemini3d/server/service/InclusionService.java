package gemini3d.server.service;

import gemini3d.server.model.InclusionSession;
import gemini3d.server.model.InclusionStepMessage;
import gemini3d.server.model.MealyProperty;
import gemini3d.server.websocket.InclusionWebSocketHandler;
import gemini3d.trace.membership.InclusionRunner;

import org.digitaltwin.automaton.model.Automaton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class InclusionService {

    private static final Logger log = LoggerFactory.getLogger(InclusionService.class);

    private final AutomatonService automatonService;
    private final TraceService traceService;
    private final InclusionWebSocketHandler webSocketHandler;

    @Value("${gemini3d.emulator.period-ms:500}")
    private long defaultPeriodMs;

    // Emulator config (mutable at runtime via POST /api/emulator/config)
    private volatile InclusionRunner.EmulatorMode emulatorMode = InclusionRunner.EmulatorMode.FIXED_PERIOD;
    private volatile long emulatorPeriodMs = 500;

    private final Map<String, InclusionSession> sessions = new ConcurrentHashMap<>();
    private final Map<String, InclusionRunner> runners = new ConcurrentHashMap<>();

    public InclusionService(AutomatonService automatonService,
                            TraceService traceService,
                            InclusionWebSocketHandler webSocketHandler) {
        this.automatonService = automatonService;
        this.traceService = traceService;
        this.webSocketHandler = webSocketHandler;
    }

    public InclusionSession start(String traceFile) {
        Automaton automaton = automatonService.getCurrent()
                .orElseThrow(() -> new IllegalStateException("No automaton loaded. POST /api/load first."));

        Path csvPath = traceService.resolveTrace(traceFile);
        String sessionId = UUID.randomUUID().toString().substring(0, 8);
        InclusionSession session = new InclusionSession(sessionId, automaton.getName(), traceFile);
        sessions.put(sessionId, session);

        // Fresh Mealy properties for this run
        List<MealyProperty> properties = automatonService.createFreshMealyProperties();

        InclusionRunner runner = new InclusionRunner(automaton, csvPath.toString(), emulatorPeriodMs);
        runner.setEmulatorMode(emulatorMode);
        runner.setEmulatorPeriodMs(emulatorPeriodMs);
        runners.put(sessionId, runner);

        // ── Step callback ──
        runner.onStep(step -> {
            if ("OK".equals(step.verdict())) session.recordOk();
            else session.recordFail();

            // Evaluate all Mealy properties
            for (MealyProperty mp : properties) {
                mp.evaluate(step.measurement(), step.step());
            }

            // Build property states: "P1:vitesseTCP >= 0.2" → "TRUE"
            Map<String, String> propStates = new LinkedHashMap<>();
            for (MealyProperty mp : properties) {
                propStates.put(mp.getId() + ":" + mp.getExpression(), mp.getStatus());
            }

            // Build confidence (100% for all, sensor uncertainty later)
            Map<String, Integer> confidence = new LinkedHashMap<>();
            for (String key : step.measurement().keySet()) {
                confidence.put(key, 100);
            }

            webSocketHandler.pushMessage(sessionId, new InclusionStepMessage(
                    "step", step.step(), step.measurement(), confidence,
                    step.previousState(), step.currentState(),
                    step.firedTransition(), step.enabledTransitions(),
                    step.verdict(), step.reason(),
                    step.valuation(), step.possibleConfigs(), propStates));
        });

        // ── Finished callback ──
        runner.onFinished(result -> {
            session.markFinished();
            runners.remove(sessionId);

            Map<String, String> finalProps = new LinkedHashMap<>();
            for (MealyProperty mp : properties) {
                finalProps.put(mp.getId() + ":" + mp.getExpression(), mp.getStatus());
            }

            webSocketHandler.pushMessage(sessionId,
                    InclusionStepMessage.finished(result.totalSteps(), result.ok(), result.fail(), finalProps));
            log.info("[{}] Finished: {} steps, {} ok, {} fail", sessionId,
                    result.totalSteps(), result.ok(), result.fail());
        });

        // ── Error callback ──
        runner.onError(msg -> {
            session.markError(msg);
            runners.remove(sessionId);
            webSocketHandler.pushMessage(sessionId, InclusionStepMessage.error(msg));
            log.error("[{}] Error: {}", sessionId, msg);
        });

        Thread thread = new Thread(() -> {
            session.markRunning(Thread.currentThread(), Thread.currentThread());
            runner.run();
        }, "Inclusion-" + sessionId);
        thread.setDaemon(true);
        thread.start();

        log.info("[{}] Started: automaton='{}', trace='{}', mode={}, period={}ms",
                sessionId, automaton.getName(), traceFile, emulatorMode, emulatorPeriodMs);
        return session;
    }

    // ── Emulator config ──

    public void setEmulatorConfig(String mode, long periodMs) {
        this.emulatorMode = "REAL_DELTA_T".equalsIgnoreCase(mode)
                ? InclusionRunner.EmulatorMode.REAL_DELTA_T
                : InclusionRunner.EmulatorMode.FIXED_PERIOD;
        this.emulatorPeriodMs = periodMs;
        log.info("Emulator config: mode={}, period={}ms", this.emulatorMode, periodMs);
    }

    public Map<String, Object> getEmulatorConfig() {
        return Map.of("mode", emulatorMode.name(), "periodMs", emulatorPeriodMs);
    }

    public Optional<InclusionSession> getSession(String id) {
        return Optional.ofNullable(sessions.get(id));
    }

    public void stopSession(String id) {
        InclusionRunner r = runners.get(id);
        if (r != null) r.stop();
        InclusionSession s = sessions.get(id);
        if (s != null) s.stop();
    }
}