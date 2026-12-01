package domox.dom.rules.tdr;

import com.deliveredtechnologies.rulebook.annotation.Rule;
import com.deliveredtechnologies.rulebook.annotation.Then;
import com.deliveredtechnologies.rulebook.annotation.When;
import com.deliveredtechnologies.rulebook.spring.RuleBean;
import domox.dom.nlp.TypedDependency;

import static domox.dom.nlp.DependencyPosPredicates.*;
import static domox.dom.nlp.DependencyTypePredicates.*;

/**
 * TDR42 — directional "from" dependency ("E1 receives from E2").
 * <p>
 * Documented as a {@code (future)} pattern in {@code docs/association-type-categorization.md} §3
 * (DEPENDENCY) and implemented here as part of TODO-28.
 * <p>
 * Matches when the current dependency is {@code nsubj(VB, E1)} and the same sentence contains an
 * {@code nmod:from(VB, E2)} governed by the same verb — the mirror of TDR21/TDR22 with the
 * directional preposition <em>from</em>.  Example:
 * <pre>
 *   "Customer receives Order from System."
 *   nsubj(receives, Customer)   → E1 = Customer
 *   nmod:from(receives, System) → E2 = System
 *   → Customer .> System   (DEPENDENCY)
 * </pre>
 * <p>
 * Unlike a plain {@code ASSOCIATION} (TDR14–TDR17, TDR22), the {@code from} phrase names a
 * <em>source</em> the subject depends on, so the relationship is recorded as a
 * {@code DependencyCdd} → {@link domox.dom.crc.model.AssociationType#DEPENDENCY}.
 */
@RuleBean
@Rule(order = 42)
public class TDR42 extends TypedDependencyRule {

    @Override
    @When
    public boolean when() {
        // Guard against null currentTd when not in FactMap
        if (currentTd == null) {
            return false;
        }
        // Spec: nsubj(VB, E1) and nmod:from(VB, E2)
        // currentTd = nsubj(VB, E1), and an nmod:from(VB, E2) dependency
        // governed by the same VB must exist
        if (!isNsubj(currentTd)
                || !isVerbA(currentTd)
                || !isNounB(currentTd)) {
            return false;
        }
        return findNmodFrom(currentTd) != null;
    }

    @Override
    @Then
    public void then() {
        // relationship.add(E1 (VB + "from") E2)
        String verb = currentTd.getA();
        String e1 = currentTd.getB();
        TypedDependency nmodFrom = findNmodFrom(currentTd);
        String e2 = nmodFrom != null ? nmodFrom.getB() : "E2";
        result = "relationship.add(" + e1 + " (" + verb + " from) " + e2 + ")";

        // Phase 1: record the match as a DependencyCdd (→ AssociationType.DEPENDENCY)
        if (ruleMatches != null && currentTd != null) {
            ruleMatches.create(
                    currentTd,
                    getRuleName(),
                    "DependencyCdd",
                    capitalizeFirstLetter(e1),
                    "ClassCdd",
                    capitalizeFirstLetter(e2),
                    result);
        }
    }

    /**
     * Finds the nmod:from(VB, E2) dependency governed by the same verb as the
     * nsubj within the same sentence.
     */
    private TypedDependency findNmodFrom(TypedDependency nsubj) {
        if (nsubj == null || nsubj.getSentence() == null) {
            return null;
        }
        for (TypedDependency td : nsubj.getSentence().getTypedDependencies()) {
            if (nmodFrom(td)
                    && td.getGovernorIndex() == nsubj.getGovernorIndex()
                    && isNounB(td)) {
                return td;
            }
        }
        return null;
    }

}
