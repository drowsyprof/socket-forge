package socketforge.extensions;

import java.util.HashSet;
import java.util.Set;

/**
 * The sets whose cards an extension's games use and no deck does (`content.rulesSets`). Set once, as the
 * server starts, like Forge's own card data. No Forge objects.
 */
public final class RulesSets {
    private RulesSets() { }

    private static volatile Set<String> codes = Set.of();

    public static void use(Extensions extensions) {
        Set<String> all = new HashSet<>();
        for (Manifest m : extensions.all()) all.addAll(m.rulesSets());
        codes = Set.copyOf(all);
    }

    public static boolean has(String set) { return set != null && codes.contains(set); }
}
