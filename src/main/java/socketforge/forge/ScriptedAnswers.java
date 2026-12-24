package socketforge.forge;

import forge.util.FSerializableFunction;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.List;

/**
 * Answers to Forge's dialogs that are known before Forge asks, so that nobody is asked. Each choice
 * takes the next answer and matches it to an option's label, and each text prompt takes it as it is.
 * A question that no answer is left for, or an answer Forge doesn't offer, gets nothing chosen, and
 * {@link #problem} says why.
 */
public final class ScriptedAnswers implements HeadlessGui.Chooser {
    private final Deque<String> answers;
    private String problem;

    public ScriptedAnswers(List<String> answers) { this.answers = new ArrayDeque<>(answers); }

    /** What went wrong, or null. */
    public String problem() { return problem; }

    private String next(String question) {
        String a = answers.poll();
        if (a == null) fails("Forge asked something that wasn't expected: " + question);
        return a;
    }

    /** The first thing to go wrong is the reason for the rest. */
    private void fails(String why) { if (problem == null) problem = why; }

    @Override public <T> List<T> getChoices(String message, int min, int max, Collection<T> choices, Collection<T> selected, FSerializableFunction<T, String> display) {
        String a = next(message);
        if (a == null) return new ArrayList<>();
        for (T t : choices) if (SetupAsker.clean(display != null ? display.apply(t) : String.valueOf(t)).equals(a)) return new ArrayList<>(List.of(t));
        fails("Forge has no " + a + " to choose here (" + message + ").");
        return new ArrayList<>();
    }

    @Override public String input(String message, String initial, List<String> options, boolean numeric) { return next(message); }

    /** Forge's message dialogs ("No custom draft files found.") say why it stops. */
    @Override public int option(String message, List<String> options, int defaultOption) {
        if (message != null) fails(message);
        return defaultOption;
    }
}
