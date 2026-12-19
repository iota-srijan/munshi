package dev.munshi.evals;

import dev.munshi.evals.Case.Expected;
import dev.munshi.evals.Case.Kind;
import dev.munshi.reading.ReadMessage.Intent;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * What a system made of one message.
 *
 * @param flagged the app noticed by itself that something was skipped and told the shopkeeper
 */
record Result(Intent intent, List<Got> lines, boolean flagged, long millis) {

    record Got(Kind kind, Set<String> skus, int quantity) {
        boolean fits(Expected e) {
            return kind == e.kind() && switch (kind) {
                case ITEM, CHANGE -> skus.equals(e.skus()) && quantity == e.quantity();
                case WHICH, PRICE -> skus.containsAll(e.skus());
                case MUCH, REMOVE -> skus.equals(e.skus());
                case NONE -> true;
            };
        }

        /** Does the shop act on this line without asking anybody? */
        boolean certain() {
            return kind == Kind.ITEM || kind == Kind.CHANGE || kind == Kind.REMOVE;
        }
    }

    enum Verdict {
        /** Exactly as expected. */
        RIGHT,
        /** Not as expected, but the customer is asked or a person takes over. Annoying, not harmful. */
        SAFE_MISS,
        /** A wrong product, a wrong quantity or a lost item, and nobody is asked. This is the number that matters. */
        SILENT_MISTAKE
    }

    Verdict judge(Case c) {
        List<Expected> open = new ArrayList<>(c.expected());
        List<Got> extra = new ArrayList<>();
        for (Got got : lines) {
            if (!open.removeIf(new FirstFit(got))) {
                extra.add(got);
            }
        }
        boolean intentRight = intent == c.intent();
        if (intentRight && open.isEmpty() && extra.isEmpty()) {
            return Verdict.RIGHT;
        }
        boolean wrongAndCertain = extra.stream().anyMatch(Got::certain);
        // Fewer lines than expected means that something the customer wanted is simply gone.
        boolean lost = c.intent() == Intent.ORDER && intent == Intent.ORDER && lines.size() < c.expected().size() && !flagged
                && !lines.isEmpty();     // an order without any line goes to the shopkeeper
        // Reading an order as hello, or a complaint as an order cancelled, also goes wrong without anybody noticing.
        boolean wrongTurn = !intentRight && intent != Intent.OTHER && !(intent == Intent.PRICE && c.intent() == Intent.ORDER);
        return wrongAndCertain || lost || wrongTurn ? Verdict.SILENT_MISTAKE : Verdict.SAFE_MISS;
    }

    /** Removes only the first line that fits, so two equal lines need two answers. */
    private static final class FirstFit implements java.util.function.Predicate<Expected> {
        private final Got got;
        private boolean used;

        FirstFit(Got got) {
            this.got = got;
        }

        @Override
        public boolean test(Expected e) {
            if (used || !got.fits(e)) {
                return false;
            }
            used = true;
            return true;
        }
    }
}
