package domox.dom.crc.model;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The <b>assembled model</b>: the one answer to "what is part of the model?".
 *
 * <p>Before this existed, three places answered that question differently — the export rendered every
 * candidate the analysis produced, the D3 diagram seeded from the approved set, and the review counted
 * its own approvals — which is how the model came to claim 168 operation lines while only 85 were
 * approved ({@code MODEL_UML_READINESS_REVIEW.md} §2.1).  Everything that needs the answer now reads
 * it here: the PlantUML export ({@code generate.ClassDiagram}) and the empty-class sweep
 * ({@code DomainModels#rejectEmptyClasses}).</p>
 *
 * <p><b>One answer, two views.</b>  {@link #includedClasses(DomainModel)} is what the model contains;
 * {@link #filteredClasses(DomainModel)} is the model's approved classes minus the ones that carry nothing
 * a reader can see — the boxes of the "Filtered model" diagram.  It is a view, not a second model: it
 * rejects nothing and changes no review (and, because a class used as an operation's argument type is
 * kept, it can contain a class the whole model itself omits).</p>
 *
 * <p><b>Why it is not a method on {@link ClassCdd}.</b>  Whether a class is <em>connected</em> is a
 * property of the model: ingestion attaches each {@link CollaboratorCdd} to its source only
 * ({@code CollaboratorCandidates}), so a class that is merely the <em>target</em> of a relation has an
 * empty {@code collaboratorList} of its own yet is unmistakably part of the diagram — it is one end of
 * a drawn edge.  Reading the model's collaboration list is the only way to see both ends.</p>
 *
 * <p>Pure and static: no state, no injected services, so it can be reasoned about (and tested) on
 * hand-built entities.</p>
 */
public final class ModelContent {

    private ModelContent() {
    }

    /**
     * The model's collaborations that are <b>material</b>: approved, and drawn between two approved
     * classes ({@link CollaboratorCdd#connectsApprovedClasses()}).
     *
     * <p>Iterating the model's list (rather than each class's own) is also what makes an association
     * appear exactly once, whichever end owns it.</p>
     */
    public static List<CollaboratorCdd> materialCollaborations(final DomainModel model) {
        if (model == null || model.collaboratorList == null) {
            return List.of();
        }
        return model.collaboratorList.stream()
                .filter(collaboration -> collaboration != null && collaboration.connectsApprovedClasses())
                .toList();
    }

    /**
     * The classes the assembled model contains: <b>approved</b>, and either carrying approved content
     * of their own ({@link ClassCdd#hasOwnModelledContent()}) or participating in a material
     * collaboration on either end.
     *
     * <p>A {@code null} model or class list counts as empty, so a hand-built or half-loaded model
     * renders an empty diagram instead of throwing.</p>
     */
    public static List<ClassCdd> includedClasses(final DomainModel model) {
        if (model == null || model.classList == null) {
            return List.of();
        }
        final List<CollaboratorCdd> material = materialCollaborations(model);
        return model.classList.stream()
                .filter(clazz -> clazz != null && clazz.isApproved())
                .filter(clazz -> isIncluded(clazz, material))
                .toList();
    }

    /**
     * The approved classes the assembled model does <em>not</em> contain — the classes the pipeline
     * rejects as "empty boxes" ({@code REVIEW_PLAYBOOK.md} §4.6).
     *
     * <p>The complement of {@link #includedClasses(DomainModel)} within the approved classes, and
     * computed from the same predicate, so the export and the sweep can never disagree about which
     * class is empty.</p>
     */
    public static List<ClassCdd> emptyClasses(final DomainModel model) {
        if (model == null || model.classList == null) {
            return List.of();
        }
        final List<CollaboratorCdd> material = materialCollaborations(model);
        return model.classList.stream()
                .filter(clazz -> clazz != null && clazz.isApproved())
                .filter(clazz -> !isIncluded(clazz, material))
                .toList();
    }

    /**
     * The sub-domains whose classes the <em>filtered</em> view always keeps, whatever their own content:
     * the business's <b>core</b> and the <b>shared</b> vocabulary the other sub-domains lean on.
     *
     * <p>Matched on the sub-domain's <em>name</em> (case-insensitively), not its
     * {@link SubDomainClassification}: {@code Shared} is a sub-domain of this model, not one of the four
     * classifications ({@code CORE} / {@code SUPPORTING} / {@code GENERIC} / {@code UNCLASSIFIED}), so a
     * classification test could not express "core or shared".</p>
     */
    private static final Set<String> ALWAYS_KEPT_SUB_DOMAINS = Set.of("core", "shared");

    /**
     * The classes the <b>filtered</b> view contains: the model's <em>approved</em> classes minus the ones
     * that carry nothing a reader can see.
     *
     * <p><b>What "nothing" means.</b>  A class is kept when it has approved content of its own (an
     * approved attribute or responsibility), when it is used as the <em>type of an approved operation's
     * approved parameter</em> — the model's own notion of "used as an argument type", the same filter the
     * operation's signature renders through ({@link ResponsibilityCdd#approvedParameters()}) — or when it
     * belongs to an {@link #ALWAYS_KEPT_SUB_DOMAINS always-kept sub-domain} (Core or Shared).  Every other
     * approved class is a box that would be drawn empty and joined to nothing: a name the reader cannot act
     * on.</p>
     *
     * <p><b>Not merely a subset of the whole model.</b>  The base is the model's approved classes, not
     * {@link #includedClasses(DomainModel)}, because two of the four keep-rules — "used as an argument
     * type" and "in Core or Shared" — can name a class the whole model <em>omits</em>: a class with no
     * content of its own and no material relation is not a box of the whole model, yet an approved
     * operation may still take it as a parameter, and a Core or Shared class is never dropped.  Those
     * classes are drawn here.  Everything else is: the filtered view keeps every class of the whole model
     * that has content, and drops the empty boxes the whole model kept only because a relation touched
     * them.</p>
     *
     * <p><b>A view, not a second model.</b>  It changes no review and rejects nothing — that is
     * {@link #emptyClasses(DomainModel)}'s job.  The connectors are the whole model's own material
     * collaborations between two kept classes (the assembler's {@code endsWithin} rule drops the rest).</p>
     */
    public static List<ClassCdd> filteredClasses(final DomainModel model) {
        if (model == null || model.classList == null) {
            return List.of();
        }
        final Set<String> argumentTypes = approvedArgumentTypes(model);
        return model.classList.stream()
                .filter(clazz -> clazz != null && clazz.isApproved())
                .filter(clazz -> isKeptWhenFiltered(clazz, argumentTypes))
                .toList();
    }

    /** Approved content of its own, or an end of a material collaboration. */
    private static boolean isIncluded(final ClassCdd clazz, final List<CollaboratorCdd> material) {
        return clazz.hasOwnModelledContent() || participatesIn(clazz, material);
    }

    /** Whether {@code clazz} is the source or the target of one of {@code material}. */
    private static boolean participatesIn(final ClassCdd clazz, final List<CollaboratorCdd> material) {
        for (final CollaboratorCdd collaboration : material) {
            if (collaboration.getSource() == clazz || collaboration.getTarget() == clazz) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether a class survives the filtered view: it has something to show of its own, is used as an
     * argument type, or sits in an always-kept sub-domain.
     */
    private static boolean isKeptWhenFiltered(final ClassCdd clazz, final Set<String> argumentTypes) {
        if (clazz.hasOwnModelledContent()) {
            return true;
        }
        final String name = clazz.getCandidateName();
        if (name != null && argumentTypes.contains(name.trim().toLowerCase(Locale.ROOT))) {
            return true;
        }
        return isAlwaysKept(clazz);
    }

    /** Whether {@code clazz} sits in a sub-domain the filtered view keeps whatever the class holds. */
    private static boolean isAlwaysKept(final ClassCdd clazz) {
        final SubDomain subDomain = clazz.getSubDomain();
        final String name = subDomain != null ? subDomain.getName() : null;
        return name != null && ALWAYS_KEPT_SUB_DOMAINS.contains(name.trim().toLowerCase(Locale.ROOT));
    }

    /**
     * The lower-cased types of every approved parameter of every approved operation in the model — the
     * classes the model uses as an argument type, and therefore the classes the filtered view keeps.
     *
     * <p>Read through {@link ResponsibilityCdd#approvedParameters()} so "used as an argument type" means
     * exactly what the operation's own signature renders: a parameter that is unreviewed or rejected is
     * not part of the model, and neither is the class it names.  A {@code null} model or list, or a
     * {@code null} entry, counts as none.</p>
     */
    private static Set<String> approvedArgumentTypes(final DomainModel model) {
        if (model == null || model.responsibilityList == null) {
            return Set.of();
        }
        return model.responsibilityList.stream()
                .filter(Objects::nonNull)
                .filter(Candidate::isApproved)
                .flatMap(operation -> operation.approvedParameters().stream())
                .map(ResponsibilityParameter::getType)
                .filter(Objects::nonNull)
                .map(type -> type.trim().toLowerCase(Locale.ROOT))
                .collect(Collectors.toSet());
    }
}
