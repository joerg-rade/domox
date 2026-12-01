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
 * TDR45 — "may be" generalization (Arora's {@code conj:or} pattern).
 * <p>
 * Literature basis: Arora et al. (MODELS'16) pattern B5 — the last unimplemented generalization
 * trigger, closed as part of TODO-29:
 * <pre>
 *   "Service may be premium service or normal service."
 *   → PremiumService --|> Service,  NormalService --|> Service
 * </pre>
 * <p>
 * Dependency sketch (from {@code scratch_pad.md}):
 * <pre>
 *   nsubj(Y, X)      # outer clause — X is the subject (the general category)
 *   cop/aux(Y, may)  # the modal + copula of the "may be" construction
 *   conj:or(Y, A)    # an alternative — A is a specialisation of X
 * </pre>
 * <p>
 * The <em>subject</em> X is the parent (the general category named before "may be"); the
 * predicate-nominal head Y and every {@code conj:or} alternative A of Y are its children.  This is
 * the opposite role assignment from TDR38, where the subject is the child — hence the "may be"
 * modal is required here as the trigger that distinguishes the construction.
 * <p>
 * Each child's name is built from its {@code amod} modifiers plus its noun (mirroring TDR40), so
 * "premium service" becomes {@code PremiumService}; a child that reduces to the parent's own name
 * is skipped.  A {@code GeneralizationCdd} is recorded per child, so Phase 2 creates the
 * {@code --|>} link exactly as TDR38–TDR40 do.
 */
@RuleBean
@Rule(order = 45)
public class TDR45 extends TypedDependencyRule {

    /** The modal auxiliaries of Arora's "may be" trigger (a "be" copula accompanies them). */
    private static final Set<String> MODALS = Set.of(
            "may", "might", "can", "could", "must", "shall", "should", "will", "would");

    @Override
    @When
    public boolean when() {
        // Guard against null currentTd when not in FactMap
        if (currentTd == null || currentTd.getSentence() == null) {
            return false;
        }
        // Spec: nsubj(Y, X) with Y=Noun and X=Noun
        if (!isNsubj(currentTd) || !isNounA(currentTd) || !isNounB(currentTd)) {
            return false;
        }
        final String head = currentTd.getA();
        if (head == null) {
            return false;
        }
        boolean hasModal = false;
        boolean hasAlternative = false;
        for (TypedDependency td : currentTd.getSentence().getTypedDependencies()) {
            if (td == currentTd) {
                continue; // skip self
            }
            String gov = td.getA();
            if (gov == null || !gov.equals(head)) {
                continue;
            }
            // cop(Y, be) or aux(Y, modal) — either spelling of the "may be" trigger
            if ((cop(td) || aux(td)) && isModalDependent(td)) {
                hasModal = true;
            }
            if (nmodOr(td) && isNounB(td)) {
                hasAlternative = true;
            }
        }
        return hasModal && hasAlternative;
    }

    @Override
    @Then
    public void then() {
        // parent = currentTd.getB() (the subject — the general category)
        final String parent = currentTd.getB();
        final String parentName = capitalizeFirstLetter(parent);
        final int headIndex = currentTd.getGovernorIndex();

        // Children: the predicate-nominal head itself, plus every conj:or alternative of it.
        recordChild(headIndex, parentName);
        for (TypedDependency td : currentTd.getSentence().getTypedDependencies()) {
            if (td == currentTd) {
                continue;
            }
            if (nmodOr(td) && isNounB(td) && headIndex == td.getGovernorIndex()) {
                recordChild(td.getDependentIndex(), parentName);
            }
        }
    }

    /**
     * Records one {@code child --|> parent} generalization for the noun at {@code childIndex},
     * naming the child with its {@code amod} modifiers and skipping a child that reduces to the
     * parent's own name.
     */
    private void recordChild(final int childIndex, final String parentName) {
        final String noun = lemmaAt(childIndex);
        if (noun == null) {
            return;
        }
        final String childName = nameWithModifiers(childIndex, noun);
        if (childName.equalsIgnoreCase(parentName)) {
            return; // "service --|> service" — nothing to generalize
        }
        result = "generalization(" + childName + " --|> " + parentName + ")";
        if (ruleMatches != null && currentTd != null) {
            ruleMatches.create(
                    currentTd,
                    getRuleName(),
                    "GeneralizationCdd",
                    childName,
                    "GeneralizationParent",
                    parentName,
                    result);
        }
    }

    /** {@code amod} modifiers of the token at {@code index}, in sentence order, + the noun. */
    private String nameWithModifiers(final int index, final String noun) {
        final StringBuilder name = new StringBuilder();
        for (TypedDependency td : currentTd.getSentence().getTypedDependencies()) {
            if (amod(td) && td.getGovernorIndex() == index) {
                name.append(capitalizeFirstLetter(td.getB()));
            }
        }
        return name + capitalizeFirstLetter(noun);
    }

    /** The lemma of the token at {@code index}, read from any dependency that mentions it. */
    private String lemmaAt(final int index) {
        for (TypedDependency td : currentTd.getSentence().getTypedDependencies()) {
            if (td.getGovernorIndex() == index) {
                return td.getA();
            }
            if (td.getDependentIndex() == index) {
                return td.getB();
            }
        }
        return null;
    }

    private static boolean isModalDependent(final TypedDependency td) {
        final String lemma = td.getB();
        return lemma != null && MODALS.contains(lemma.toLowerCase());
    }

}
