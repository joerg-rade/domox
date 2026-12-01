package domox.dom.rules.tdr;

import com.deliveredtechnologies.rulebook.annotation.Rule;
import com.deliveredtechnologies.rulebook.annotation.Then;
import com.deliveredtechnologies.rulebook.annotation.When;
import com.deliveredtechnologies.rulebook.spring.RuleBean;
import domox.dom.nlp.TypedDependency;

import java.util.Set;

import static domox.dom.nlp.DependencyPosPredicates.*;
import static domox.dom.nlp.DependencyTypePredicates.*;

/**
 * TDR43 — directional transfer dependency ("E1 sent to E2").
 * <p>
 * Documented as a {@code (future)} pattern in {@code docs/association-type-categorization.md} §3
 * (DEPENDENCY) and implemented here as part of TODO-28.
 * <p>
 * Matches when the current dependency is {@code dobj(VB, E1)} whose verb is one of the transfer
 * verbs {@code send}, {@code forward} or {@code route}, and the same sentence contains an
 * {@code nmod:to(VB, E2)} governed by the same verb.  Example:
 * <pre>
 *   "System sends Report to User."
 *   dobj(sends, Report)     → E1 = Report
 *   nmod:to(sends, User)    → E2 = User
 *   → Report .> User   (DEPENDENCY)
 * </pre>
 * <p>
 * The verb restriction distinguishes this rule from TDR18 (which records the same
 * {@code nmod:to} flow for <em>any</em> verb as a plain {@code ASSOCIATION}): only a verb whose
 * meaning <em>is</em> a directed transfer makes the object a thing that depends on the target, so
 * only then is the relationship recorded as a {@code DependencyCdd}
 * ({@link domox.dom.crc.model.AssociationType#DEPENDENCY}).
 * <p>
 * Where a sentence also carries a subject, TDR18 fires on the same pair and the association keeps
 * whichever type reaches {@code CollaboratorCandidates#findOrCreate} first — the overlap the
 * registry notes for this rule.
 */
@RuleBean
@Rule(order = 43)
public class TDR43 extends TypedDependencyRule {

    /**
     * Verbs whose meaning is a directed transfer; the object of such a verb depends on the
     * {@code to} target.  Kept local (not a configured vocabulary) because the list is small and
     * specific to this one pattern.
     */
    private static final Set<String> TRANSFER_VERBS = Set.of("send", "forward", "route");

    @Override
    @When
    public boolean when() {
        // Guard against null currentTd when not in FactMap
        if (currentTd == null) {
            return false;
        }
        // Spec: dobj(VB, E1) and nmod:to(VB, E2) where VB ∈ {send, forward, route}
        if (!dobj(currentTd)
                || !isVerbA(currentTd)
                || !isNounB(currentTd)) {
            return false;
        }
        final String verb = currentTd.getA();
        if (verb == null || !TRANSFER_VERBS.contains(verb.toLowerCase())) {
            return false;
        }
        return findNmodTo(currentTd) != null;
    }

    @Override
    @Then
    public void then() {
        // relationship.add(E1 (VB + "to") E2)
        String verb = currentTd.getA();
        String e1 = currentTd.getB();
        TypedDependency nmodTo = findNmodTo(currentTd);
        String e2 = nmodTo != null ? nmodTo.getB() : "E2";
        result = "relationship.add(" + e1 + " (" + verb + " to) " + e2 + ")";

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
     * Finds the nmod:to(VB, E2) dependency governed by the same verb as the
     * dobj within the same sentence.
     */
    private TypedDependency findNmodTo(TypedDependency dobj) {
        if (dobj == null || dobj.getSentence() == null) {
            return null;
        }
        for (TypedDependency td : dobj.getSentence().getTypedDependencies()) {
            if (nmodTo(td)
                    && td.getGovernorIndex() == dobj.getGovernorIndex()
                    && isNounB(td)) {
                return td;
            }
        }
        return null;
    }

}
