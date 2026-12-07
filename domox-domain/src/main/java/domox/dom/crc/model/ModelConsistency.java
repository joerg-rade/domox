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
 * <p><b>The same rule in Coad's colours — the class's {@link ClassType}.</b>  A subclass is a kind
 * of its super-class, so it carries the super-class's <em>colour</em>: a {@code ROLE} can never be a
 * kind of {@code PARTY_PLACE_THING}, nor a {@code DESCRIPTION} a kind of {@code MOMENT_INTERVAL}.
 * The colour is suggested from the class's own shape alone
 * ({@code ClassArchetypeClassifier#suggestArchetype}), so the model drew the very same contradiction
 * in colour that it drew in stereotype — the abstract {@code PartyRole} (a {@link ClassType#ROLE})
 * had subclasses spanning all four colours.  {@link #reconcileClassTypes(DomainModel)} reconciles it
 * by the same <em>inheritance-beats-shape</em> rule, with the precedence {@code MOMENT_INTERVAL &gt;
 * ROLE &gt; PARTY_PLACE_THING &gt; DESCRIPTION} (see that method for why {@code DESCRIPTION} must
 * lose).</p>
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

    /**
     * The model's <b>material generalizations that cross two differing {@link ClassType}s</b> — an
     * is-a edge the model draws while its two ends carry different Coad colours.
     *
     * <p>The colour twin of {@link #crossArchetypeGeneralizations(DomainModel)}: same scope (an
     * approved {@link AssociationType#GENERALIZATION} between two approved classes), read through
     * {@link ModelContent#materialCollaborations(DomainModel)}.  A {@code null} model, or one with no
     * such edge, yields an empty list.</p>
     */
    public static List<CollaboratorCdd> crossColorGeneralizations(final DomainModel model) {
        return ModelContent.materialCollaborations(model).stream()
                .filter(ModelConsistency::isCrossColorGeneralization)
                .toList();
    }

    /**
     * Whether a collaboration is a {@link AssociationType#GENERALIZATION} whose two ends carry
     * differing {@link ClassType}s (Coad colours).
     *
     * <p>A {@code null} collaboration, a non-generalization, or one with a {@code null} end is not a
     * violation (a hand-built or half-loaded model reports none rather than throwing).</p>
     */
    public static boolean isCrossColorGeneralization(final CollaboratorCdd collaboration) {
        if (collaboration == null || collaboration.getType() != AssociationType.GENERALIZATION) {
            return false;
        }
        final ClassCdd source = collaboration.getSource();
        final ClassCdd target = collaboration.getTarget();
        return source != null && target != null
                && source.classType != target.classType;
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

    /**
     * <b>Reconciles</b> every class's {@link ClassType} (Coad colour) with the colour it
     * <em>inherits</em>: a class that is the source of a generalization takes the colour of the
     * super-class it inherits from, so the model stops drawing an is-a edge across two colours.
     *
     * <p>The colour twin of {@link #reconcileDddArchetypes(DomainModel)}, and the fix for the same
     * contradiction seen in Coad's vocabulary: the abstract {@code PartyRole} is a {@link
     * ClassType#ROLE}, yet its subclasses were classified across all four colours, because each was
     * classified from its own shape alone.  <b>Inheritance beats shape</b>: a subclass of a
     * {@code ROLE} <em>is</em> a role.</p>
     *
     * <p><b>The precedence is {@code MOMENT_INTERVAL &gt; ROLE &gt; PARTY_PLACE_THING &gt;
     * DESCRIPTION}.</b>  {@code DESCRIPTION} is last for a reason that ties this rule to the DDD one:
     * it is the <em>only</em> colour that maps to {@link DddArchetype#VALUE_OBJECT}
     * ({@code ClassArchetypeClassifier#suggestDddArchetype} maps every other colour to {@code ENTITY}),
     * so letting a description dominate would let a class's reconciled colour disagree with its
     * reconciled DDD archetype — a value object can never be the super-class's identity.  Because
     * {@code map(colour)} is monotone in this rank, the colour-dominance and archetype-dominance
     * passes always agree.  Among the rest, Coad's own question order is the strength order: the more
     * distinctive the classification (moment-interval first, role next, the party/place/thing fallback
     * last), the stronger its claim.</p>
     *
     * <p><b>Idempotent and re-derivable</b>, exactly as {@link #reconcileDddArchetypes(DomainModel)}:
     * it writes only the classes that disagree, so a second run changes nothing, and a generalization
     * <em>cycle</em> is left alone rather than followed forever.</p>
     *
     * @return the number of classes whose colour was corrected
     */
    public static int reconcileClassTypes(final DomainModel model) {
        if (model == null || model.collaboratorList == null) {
            return 0;
        }
        final Map<ClassCdd, List<ClassCdd>> parentsOf = parentsOf(model);
        if (parentsOf.isEmpty()) {
            return 0;
        }
        final Map<ClassCdd, ClassType> memo = new IdentityHashMap<>();
        int corrections = 0;
        for (final ClassCdd clazz : parentsOf.keySet()) {
            final ClassType inherited = inheritedClassType(clazz, parentsOf, memo, new HashSet<>());
            if (inherited != null && clazz.classType != inherited) {
                clazz.classType = inherited;
                corrections++;
            }
        }
        return corrections;
    }

    /**
     * The colour {@code clazz} inherits: the strongest colour among its super-classes, each resolved
     * the same way.  A class with no super-class keeps its own; a cycle keeps the class's own.
     */
    private static ClassType inheritedClassType(final ClassCdd clazz,
                                                final Map<ClassCdd, List<ClassCdd>> parentsOf,
                                                final Map<ClassCdd, ClassType> memo,
                                                final Set<ClassCdd> visiting) {
        final List<ClassCdd> parents = parentsOf.get(clazz);
        if (parents == null || parents.isEmpty()) {
            return clazz.classType;
        }
        if (memo.containsKey(clazz)) {
            return memo.get(clazz);
        }
        if (!visiting.add(clazz)) {
            return clazz.classType;
        }
        ClassType strongest = null;
        for (final ClassCdd parent : parents) {
            strongest = dominateClassType(strongest, inheritedClassType(parent, parentsOf, memo, visiting));
        }
        visiting.remove(clazz);
        memo.put(clazz, strongest);
        return strongest;
    }

    /**
     * The stronger of two colours: {@code MOMENT_INTERVAL} &gt; {@code ROLE} &gt;
     * {@code PARTY_PLACE_THING} &gt; {@code DESCRIPTION} (see {@link #reconcileClassTypes(DomainModel)}
     * for why {@code DESCRIPTION} ranks last).
     */
    private static ClassType dominateClassType(final ClassType a, final ClassType b) {
        if (a == null) {
            return b;
        }
        if (b == null) {
            return a;
        }
        return rankClassType(a) >= rankClassType(b) ? a : b;
    }

    private static int rankClassType(final ClassType type) {
        if (type == ClassType.MOMENT_INTERVAL) {
            return 3;
        }
        if (type == ClassType.ROLE) {
            return 2;
        }
        if (type == ClassType.PARTY_PLACE_THING) {
            return 1;
        }
        return 0;
    }

    private static String nameOf(final ClassCdd clazz) {
        final String name = clazz.getCandidateName();
        return name == null ? "" : name;
    }
}
