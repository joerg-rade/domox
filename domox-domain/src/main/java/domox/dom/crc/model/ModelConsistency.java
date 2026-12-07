package domox.dom.crc.model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The <b>model-consistency rules</b>: the invariants the assembled model must satisfy to be a
 * coherent DDD model, and the questions a reviewer (or a guardrail) reads from them.
 *
 * <p>Separate from {@link ModelContent}, which answers <em>what the model contains</em>.  This
 * answers <em>whether what it contains is coherent</em>.  The two are independent, and that
 * independence is the point: a class can be part of the model (there) and still contradict the
 * model's own classification (here) — which is exactly how a diagram came to draw a
 * {@code <<Value Object>>} as a kind of {@code <<Entity>>}.</p>
 *
 * <p><b>The rule that matters most — the archetype of a generalization.</b>  A class inherits its
 * super-class's <em>identity semantics</em>: an {@link DddArchetype#ENTITY} is distinguished by
 * identity, a {@link DddArchetype#VALUE_OBJECT} by its values.  A value object cannot be a kind of
 * entity, nor an entity a kind of value object, nor either a kind of {@link DddArchetype#SERVICE},
 * so a material {@link AssociationType#GENERALIZATION} across two <em>differing</em> archetypes is
 * a contradiction the diagram draws as a plain is-a line.</p>
 *
 * <p>The archetype is set from a class's <em>own shape alone</em> ({@code
 * ClassArchetypeClassifier#suggestDddArchetype}) and the edge from the edge alone
 * ({@code ClassDiagram#edgeOf}); nothing cross-checks the two, which is why this rule exists as its
 * own answer rather than as a branch inside either.</p>
 *
 * <p>Pure and static: no state, no injected services, so it is reasoned about (and tested) on
 * hand-built entities.  It <b>reports</b>; it never edits — reconciling a violation is a separate,
 * explicit pass.</p>
 */
public final class ModelConsistency {

    private ModelConsistency() {
    }

    /**
     * The model's <b>material generalizations that cross two differing {@link DddArchetype}s</b> —
     * an edge the model draws as an is-a line while its two ends disagree about what kind of thing
     * they are.
     *
     * <p>Read through {@link ModelContent#materialCollaborations(DomainModel)} so the scope is the
     * model's own: an approved {@link AssociationType#GENERALIZATION} drawn between two approved
     * classes.  A {@code null} model, or one with no such edge, yields an empty list.</p>
     */
    public static List<CollaboratorCdd> crossArchetypeGeneralizations(final DomainModel model) {
        return ModelContent.materialCollaborations(model).stream()
                .filter(ModelConsistency::isCrossArchetypeGeneralization)
                .toList();
    }

    /**
     * Whether a collaboration is a {@link AssociationType#GENERALIZATION} whose two ends carry
     * differing {@link DddArchetype}s.
     *
     * <p>A {@code null} collaboration, a non-generalization, or one with a {@code null} end is not
     * a violation (a hand-built or half-loaded model reports none rather than throwing).</p>
     */
    public static boolean isCrossArchetypeGeneralization(final CollaboratorCdd collaboration) {
        if (collaboration == null || collaboration.getType() != AssociationType.GENERALIZATION) {
            return false;
        }
        final ClassCdd source = collaboration.getSource();
        final ClassCdd target = collaboration.getTarget();
        return source != null && target != null
                && source.dddArchetype != target.dddArchetype;
    }

    // ---- reconciliation -----------------------------------------------------------------------

    /**
     * <b>Reconciles</b> every class's {@link DddArchetype} with the archetype it <em>inherits</em>:
     * a class that is the source of a generalization takes the archetype of the super-class it
     * inherits from, so the model stops drawing an is-a edge across two differing archetypes.
     *
     * <p><b>Inheritance beats shape.</b>  A class's own archetype is suggested from its shape alone
     * ({@code ClassArchetypeClassifier#suggestDddArchetype}), but a class that inherits from an entity
     * <em>is</em> an entity whatever its own shape suggested, so the inherited archetype wins.  This is
     * the reconciliation {@link #crossArchetypeGeneralizations(DomainModel)} reports the need for.</p>
     *
     * <p><b>Entity dominates.</b>  Identity is inherited and cannot be shed, so a class whose
     * super-classes disagree — one an entity, another a value object that is itself the entity's
     * sub-type — is an entity.  The precedence is {@code ENTITY &gt; VALUE_OBJECT &gt; SERVICE}; a class
     * with no generalization at all keeps its own shape-derived archetype, so a standalone
     * {@code SERVICE} stays one.</p>
     *
     * <p><b>Idempotent and re-derivable.</b>  It reads the model's generalizations and the classes'
     * own archetypes and writes only the classes that disagree, so a second run changes nothing and a
     * model re-derived after a rule change is reconciled the same way.  A generalization <em>cycle</em>
     * (itself a model defect) is left alone rather than followed forever.</p>
     *
     * @return the number of classes whose archetype was corrected
     */
    public static int reconcileDddArchetypes(final DomainModel model) {
        if (model == null || model.collaboratorList == null) {
            return 0;
        }
        final Map<ClassCdd, List<ClassCdd>> parentsOf = parentsOf(model);
        if (parentsOf.isEmpty()) {
            return 0;
        }
        final Map<ClassCdd, DddArchetype> memo = new IdentityHashMap<>();
        int corrections = 0;
        for (final ClassCdd clazz : parentsOf.keySet()) {
            final DddArchetype inherited = inheritedArchetype(clazz, parentsOf, memo, new HashSet<>());
            if (inherited != null && clazz.dddArchetype != inherited) {
                clazz.dddArchetype = inherited;
                corrections++;
            }
        }
        return corrections;
    }

    /** child → the super-classes it generalizes, deduplicated, in a deterministic order. */
    private static Map<ClassCdd, List<ClassCdd>> parentsOf(final DomainModel model) {
        final List<CollaboratorCdd> edges = model.collaboratorList.stream()
                .filter(collaboration -> collaboration != null
                        && collaboration.getType() == AssociationType.GENERALIZATION)
                .filter(collaboration -> collaboration.getSource() != null
                        && collaboration.getTarget() != null
                        && collaboration.getSource() != collaboration.getTarget())
                .sorted(Comparator
                        .comparing((CollaboratorCdd c) -> nameOf(c.getSource()))
                        .thenComparing(c -> nameOf(c.getTarget())))
                .toList();
        final Map<ClassCdd, List<ClassCdd>> parentsOf = new LinkedHashMap<>();
        for (final CollaboratorCdd edge : edges) {
            final List<ClassCdd> parents = parentsOf.computeIfAbsent(edge.getSource(), k -> new ArrayList<>());
            if (!parents.contains(edge.getTarget())) {
                parents.add(edge.getTarget());
            }
        }
        return parentsOf;
    }

    /**
     * The archetype {@code clazz} inherits: the strongest archetype among its super-classes, each
     * resolved the same way.  A class with no super-class keeps its own; a cycle keeps the class's own.
     */
    private static DddArchetype inheritedArchetype(final ClassCdd clazz,
                                                   final Map<ClassCdd, List<ClassCdd>> parentsOf,
                                                   final Map<ClassCdd, DddArchetype> memo,
                                                   final Set<ClassCdd> visiting) {
        final List<ClassCdd> parents = parentsOf.get(clazz);
        if (parents == null || parents.isEmpty()) {
            return clazz.dddArchetype;
        }
        if (memo.containsKey(clazz)) {
            return memo.get(clazz);
        }
        if (!visiting.add(clazz)) {
            return clazz.dddArchetype;
        }
        DddArchetype strongest = null;
        for (final ClassCdd parent : parents) {
            strongest = dominate(strongest, inheritedArchetype(parent, parentsOf, memo, visiting));
        }
        visiting.remove(clazz);
        memo.put(clazz, strongest);
        return strongest;
    }

    /** The stronger of two archetypes: {@code ENTITY} &gt; {@code VALUE_OBJECT} &gt; {@code SERVICE}. */
    private static DddArchetype dominate(final DddArchetype a, final DddArchetype b) {
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        return rank(a) >= rank(b) ? a : b;
    }

    private static int rank(final DddArchetype archetype) {
        if (archetype == DddArchetype.ENTITY) {
            return 2;
        }
        if (archetype == DddArchetype.VALUE_OBJECT) {
            return 1;
        }
        return 0;
    }

    private static String nameOf(final ClassCdd clazz) {
        final String name = clazz.getCandidateName();
        return name == null ? "" : name;
    }
}
