package domox.dom.nlp;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit guardrail for {@link DependencyTypePredicates} — the relation-type half of the dependency
 * predicates.  Each predicate is exercised on a type it recognises and a type it must reject, so
 * both arms of every comparison (and the {@code contains}/{@code startsWith} branches of the
 * "obl-ish" predicates) are pinned.
 */
class DependencyTypePredicatesTest {

    @Test
    void subjectObjectAndModifierRelations() {
        assertThat(DependencyTypePredicates.isNsubj(dep(TdType.NSUBJ))).isTrue();
        assertThat(DependencyTypePredicates.isNsubj(dep(TdType.OBJ))).isFalse();
        assertThat(DependencyTypePredicates.isNsubjPass(dep(TdType.NSUBJPASS))).isTrue();
        assertThat(DependencyTypePredicates.isNsubjPass(dep(TdType.NSUBJ))).isFalse();
        assertThat(DependencyTypePredicates.isCompound(dep(TdType.COMPOUND))).isTrue();
        assertThat(DependencyTypePredicates.isCompound(dep(TdType.OBJ))).isFalse();
        assertThat(DependencyTypePredicates.dobj(dep(TdType.OBJ))).isTrue();
        assertThat(DependencyTypePredicates.dobj(dep(TdType.NSUBJ))).isFalse();
        assertThat(DependencyTypePredicates.iobj(dep(TdType.OBL))).isTrue();
        assertThat(DependencyTypePredicates.iobj(dep(TdType.OBJ))).isFalse();
        assertThat(DependencyTypePredicates.amod(dep(TdType.AMOD))).isTrue();
        assertThat(DependencyTypePredicates.amod(dep(TdType.ADVMOD))).isFalse();
        assertThat(DependencyTypePredicates.advmod(dep(TdType.ADVMOD))).isTrue();
        assertThat(DependencyTypePredicates.advmod(dep(TdType.AMOD))).isFalse();
    }

    @Test
    void prepositionalObjectRecognisesTheOblFamily() {
        assertThat(DependencyTypePredicates.pobj(dep(TdType.OBL))).isTrue();
        assertThat(DependencyTypePredicates.pobj(dep(TdType.OBL_IN))).isTrue();
        assertThat(DependencyTypePredicates.pobj(dep(TdType.OBL_TO))).isTrue();
        assertThat(DependencyTypePredicates.pobj(dep(TdType.NSUBJ))).isFalse();
    }

    @Test
    void nmodRelations() {
        assertThat(DependencyTypePredicates.nmodOf(dep(TdType.NMOD_OF))).isTrue();
        assertThat(DependencyTypePredicates.nmodOf(dep(TdType.NMOD))).isFalse();
        assertThat(DependencyTypePredicates.nmodIn(dep(TdType.OBL_IN))).isTrue();
        assertThat(DependencyTypePredicates.nmodIn(dep(TdType.NMOD))).isTrue();
        assertThat(DependencyTypePredicates.nmodIn(dep(TdType.OBJ))).isFalse();
        assertThat(DependencyTypePredicates.nmodTo(dep(TdType.OBL_TO))).isTrue();
        assertThat(DependencyTypePredicates.nmodTo(dep(TdType.OBL_IN))).isFalse();
        assertThat(DependencyTypePredicates.nmodOn(dep(TdType.NMOD_ON))).isTrue();
        assertThat(DependencyTypePredicates.nmodOn(dep(TdType.OBL_ON))).isTrue();
        assertThat(DependencyTypePredicates.nmodOn(dep(TdType.NMOD_OF))).isFalse();
        assertThat(DependencyTypePredicates.nmodFor(dep(TdType.NMOD_FOR))).isTrue();
        assertThat(DependencyTypePredicates.nmodFor(dep(TdType.OBL_FOR))).isTrue();
        assertThat(DependencyTypePredicates.nmodFor(dep(TdType.NMOD_OF))).isFalse();
        assertThat(DependencyTypePredicates.nmodBy(dep(TdType.OBL_BY))).isTrue();
        assertThat(DependencyTypePredicates.nmodBy(dep(TdType.NMOD))).isTrue();
        assertThat(DependencyTypePredicates.nmodBy(dep(TdType.NMOD_OF))).isFalse();
        assertThat(DependencyTypePredicates.nmodWith(dep(TdType.NMOD_WITH))).isTrue();
        assertThat(DependencyTypePredicates.nmodWith(dep(TdType.OBL_WITH))).isTrue();
        assertThat(DependencyTypePredicates.nmodWith(dep(TdType.NMOD_OF))).isFalse();
        assertThat(DependencyTypePredicates.nmodPoss(dep(TdType.NMOD_POSS))).isTrue();
        assertThat(DependencyTypePredicates.nmodPoss(dep(TdType.NMOD))).isFalse();
    }

    @Test
    void nmodRelationsRecognisedBySubstring() {
        assertThat(DependencyTypePredicates.nmodFrom(dep(TdType.NMOD_FROM))).isTrue();
        assertThat(DependencyTypePredicates.nmodFrom(dep(TdType.OBL_IN))).isFalse();
        assertThat(DependencyTypePredicates.nmodAs(dep(TdType.OBL_AS))).isTrue();
        assertThat(DependencyTypePredicates.nmodAs(dep(TdType.OBJ))).isFalse();
        assertThat(DependencyTypePredicates.nmodAgent(dep(TdType.OBL_AGENT))).isTrue();
        assertThat(DependencyTypePredicates.nmodAgent(dep(TdType.OBL_IN))).isFalse();
    }

    @Test
    void clauseRelations() {
        assertThat(DependencyTypePredicates.appos(dep(TdType.APPOS))).isTrue();
        assertThat(DependencyTypePredicates.appos(dep(TdType.ACL))).isFalse();
        assertThat(DependencyTypePredicates.acl(dep(TdType.ACL))).isTrue();
        assertThat(DependencyTypePredicates.acl(dep(TdType.APPOS))).isFalse();
        assertThat(DependencyTypePredicates.aclRelcl(dep(TdType.ACL_RELCL))).isTrue();
        assertThat(DependencyTypePredicates.aclRelcl(dep(TdType.ACL))).isTrue();
        assertThat(DependencyTypePredicates.aclRelcl(dep(TdType.APPOS))).isFalse();
        assertThat(DependencyTypePredicates.mark(dep(TdType.MARK))).isTrue();
        assertThat(DependencyTypePredicates.mark(dep(TdType.ACL))).isFalse();
        assertThat(DependencyTypePredicates.xcomp(dep(TdType.XCOMP))).isTrue();
        assertThat(DependencyTypePredicates.xcomp(dep(TdType.MARK))).isFalse();
        assertThat(DependencyTypePredicates.advcl(dep(TdType.ADVCL))).isTrue();
        assertThat(DependencyTypePredicates.advcl(dep(TdType.ADVMOD))).isFalse();
    }

    @Test
    void quantifierCopulaAndAuxiliaryRelations() {
        assertThat(DependencyTypePredicates.nummod(dep(TdType.NUMMOD))).isTrue();
        assertThat(DependencyTypePredicates.nummod(dep(TdType.DET))).isFalse();
        assertThat(DependencyTypePredicates.det(dep(TdType.DET))).isTrue();
        assertThat(DependencyTypePredicates.det(dep(TdType.NUMMOD))).isFalse();
        assertThat(DependencyTypePredicates.cop(dep(TdType.COP))).isTrue();
        assertThat(DependencyTypePredicates.cop(dep(TdType.AUX))).isFalse();
        assertThat(DependencyTypePredicates.aux(dep(TdType.AUX))).isTrue();
        assertThat(DependencyTypePredicates.aux(dep(TdType.COP))).isFalse();
    }

    @Test
    void conjunctionAndNegationRelations() {
        assertThat(DependencyTypePredicates.nmodAnd(dep(TdType.CONJ_AND))).isTrue();
        assertThat(DependencyTypePredicates.nmodAnd(dep(TdType.CONJ_OR))).isFalse();
        assertThat(DependencyTypePredicates.nmodOr(dep(TdType.CONJ_OR))).isTrue();
        assertThat(DependencyTypePredicates.nmodOr(dep(TdType.CONJ_AND))).isFalse();
    }

    @Test
    void negationHasNoMatchingType() {
        assertThat(DependencyTypePredicates.neg(dep(TdType.ADVMOD))).isFalse();
        assertThat(DependencyTypePredicates.neg(dep(TdType.AUX))).isFalse();
    }

    private static TypedDependency dep(final TdType type) {
        final TypedDependency td = new TypedDependency();
        td.setType(type);
        return td;
    }
}
