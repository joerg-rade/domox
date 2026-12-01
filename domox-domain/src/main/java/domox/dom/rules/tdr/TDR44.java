package domox.dom.rules.tdr;

import com.deliveredtechnologies.rulebook.annotation.Rule;
import com.deliveredtechnologies.rulebook.annotation.Then;
import com.deliveredtechnologies.rulebook.annotation.When;
import com.deliveredtechnologies.rulebook.spring.RuleBean;

import static domox.dom.nlp.DependencyPosPredicates.*;
import static domox.dom.nlp.DependencyTypePredicates.*;

/**
 * TDR44 — surface / containment aggregation ("E1 on E2").
 * <p>
 * Documented as a {@code (future)} pattern in {@code docs/association-type-categorization.md} §4
 * (AGGREGATION) and implemented here as part of TODO-28.
 * <p>
 * Matches the noun-in-noun {@code nmod:on(E1, E2)} construction — the surface preposition the
 * categorization doc maps to aggregation (the part sits on the whole but keeps its own lifecycle).
 * Example:
 * <pre>
 *   "notifications on device."
 *   nmod:on(notifications, device)  → notifications *-> device   (AGGREGATION)
 * </pre>
 * <p>
 * Recorded as an {@code AggregationCdd} → {@link domox.dom.crc.model.AssociationType#AGGREGATION}
 * (UML empty diamond), not a plain {@code ASSOCIATION}.  A conservative choice, exactly as the doc
 * argues for containment generally: aggregation is the weaker of the two "has-a" forms and can be
 * promoted to composition in the UI.
 */
@RuleBean
@Rule(order = 44)
public class TDR44 extends TypedDependencyRule {

    @Override
    @When
    public boolean when() {
        // Guard against null currentTd when not in FactMap
        if (currentTd == null || currentTd.getSentence() == null) {
            return false;
        }
        // Spec: nmod:on(E1, E2) with E1=Noun and E2=Noun
        return nmodOn(currentTd)
                && isNounA(currentTd)
                && isNounB(currentTd);
    }

    @Override
    @Then
    public void then() {
        // relationship.add(E1 (on) E2)
        String e1 = currentTd.getA();
        String e2 = currentTd.getB();
        result = "relationship.add(" + e1 + " (on) " + e2 + ")";

        // Phase 1: record the match as an AggregationCdd (→ AssociationType.AGGREGATION)
        if (ruleMatches != null && currentTd != null) {
            ruleMatches.create(
                    currentTd,
                    getRuleName(),
                    "AggregationCdd",
                    capitalizeFirstLetter(e1),
                    "ClassCdd",
                    capitalizeFirstLetter(e2),
                    result);
        }
    }

}
