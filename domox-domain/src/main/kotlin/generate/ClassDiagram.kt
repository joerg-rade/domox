/*
 *  Licensed to the Apache Software Foundation (ASF) under one
 *  or more contributor license agreements.  See the NOTICE file
 *  distributed with this work for additional information
 *  regarding copyright ownership.  The ASF licenses this file
 *  to you under the Apache License, Version 2.0 (the
 *  "License"); you may not use this file except in compliance
 *  with the License.  You may obtain a copy of the License at
 *
 *        http://www.apache.org/licenses/LICENSE-2.0
 *
 *  Unless required by applicable law or agreed to in writing,
 *  software distributed under the License is distributed on an
 *  "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 *  KIND, either express or implied.  See the License for the
 *  specific language governing permissions and limitations
 *  under the License.
 */
package generate

import domox.dom.crc.model.AssociationType
import domox.dom.crc.model.ClassCdd
import domox.dom.crc.model.CollaboratorCdd
import domox.dom.crc.model.DomainModel
import domox.dom.crc.model.ModelContent
import domox.dom.crc.model.ResponsibilityCdd
import domox.dom.crc.model.SubDomainClassification
import domox.dom.rdf.UmlDiagramLayout
import java.util.Locale

/**
 * Assembles the model's class diagrams — as PlantUML text and as the graph the D3 panel draws — from the
 * **reviewed** candidates.
 *
 * <p><b>Review-aware, not a dump.</b>  The export used to render every class and every member the
 * analysis produced, whatever the review said — which is why the assembled model claimed 168
 * operation lines when only 85 were approved, and 88 attribute lines when only 9 were
 * ({@code MODEL_UML_READINESS_REVIEW.md} §2.1).  Every diagram assembled here contains only what the
 * review approved, and only classes that have something to say (see
 * {@link ModelContent#includedClasses(DomainModel)}).</p>
 *
 * <p><b>Four views, two forms.</b>  Each of the four views below exists as PlantUML text
 * ([build], [buildFiltered], [buildForSubDomain], [buildSubDomainOverview] — served as a download by
 * {@code DomainModels#downloadPlantUml}) and as a [Graph] ([graph], [graphFiltered], [graphForSubDomain],
 * [graphOverview] — laid out by {@code UmlDiagramLayout#render} and drawn by the browser).  Both forms
 * read the same class list and the same collaboration list, so they cannot disagree about what the model
 * contains.</p>
 *
 * <ul>
 *   <li>[build] — the whole model, flat: every included class and every material edge between two of
 *       them.</li>
 *   <li>[buildFiltered] — the model's approved classes that carry something a reader can see: an approved
 *       attribute or operation, a use as an operation's argument type, or a place in the Core or Shared
 *       sub-domain (see {@link ModelContent#filteredClasses}).  It is the whole model minus its empty
 *       boxes — and, for the two keep-rules that can name a class the whole model omits, it may draw a box
 *       back.  The "Filtered model" tab.</li>
 *   <li>[buildForSubDomain] — one diagram per sub-domain: the included classes assigned to it and the
 *       edges <em>wholly inside</em> it.  Edges that leave the sub-domain are deliberately dropped —
 *       they are what the overview is for, and drawing them here would need a boundary stub for every
 *       neighbour.</li>
 *   <li>[buildSubDomainOverview] — one node per sub-domain (plus an {@code Unassigned} node when
 *       classes have no sub-domain) and one edge per distinct cross-sub-domain relation, labelled with
 *       how many collaborations it aggregates.  This is the map that says how the sub-domains relate;
 *       the per-sub-domain diagrams say what is inside each.  Its D3 form ([graphOverview]) draws each
 *       node as a UML <b>package</b> and lists inside it the classes of that sub-domain which relate to a
 *       class outside it — the classes the connectors between packages belong to.</li>
 * </ul>
 *
 * <p><b>What "included" means.</b>  {@link ModelContent#includedClasses(DomainModel)} answers it and
 * this class only renders the answer: a class is in the diagram when it is <em>approved</em> and
 * either carries approved content of its own or is an end of a material collaboration.  The second
 * half is the "no empty boxes" rule of the playbook (§4.6) — an approved class with neither draws as
 * an empty rectangle, so it is left out of the diagram and rejected in the review
 * ({@code DomainModels#rejectEmptyClasses}).</p>
 *
 * <p><b>Identity.</b>  Membership of a class in the diagram is tested by object identity
 * ({@link java.util.Set} over the entity, which defines no {@code equals}) — the classes and the
 * collaborators' endpoints all come from the model's own lists, so the same row is the same
 * instance.</p>
 */
class ClassDiagram {

    /** The whole model: every included class, and every material edge between two included classes. */
    fun build(dm: DomainModel): String = render(dm, ModelContent.includedClasses(dm))

    /**
     * The model <em>filtered</em>: the whole model's boxes minus the classes that carry nothing a reader
     * can see, plus the classes an approved operation takes as an argument — the "Filtered model" tab of
     * {@code UmlDiagramSet}.
     *
     * <p>{@link ModelContent#filteredClasses} answers which classes are left; everything else about the
     * rendering is {@link #build}'s.  Every connector is the whole model's own, so an edge to a class the
     * filter dropped is dropped with it — the picture is the whole model's, with its empty boxes and their
     * connectors removed, and a kept class drawn even where the whole model omitted it.</p>
     */
    fun buildFiltered(dm: DomainModel): String = render(dm, ModelContent.filteredClasses(dm))

    /**
     * One sub-domain's diagram: its included classes and the material edges wholly inside it.
     *
     * @param subDomainName the sub-domain's name, matched case-insensitively; blank selects nothing
     *                      (rather than everything, which a blank parameter would otherwise mean)
     */
    fun buildForSubDomain(dm: DomainModel, subDomainName: String?): String =
        render(dm, subDomainClasses(dm, subDomainName))

    /**
     * The names of the sub-domains that would produce a non-empty diagram — the sub-domain tabs of
     * {@code UmlDiagramSet}, i.e. the "one diagram per sub-domain" list.
     *
     * <p>Classes with no sub-domain are not a diagram of their own; they appear as the
     * {@code Unassigned} node of the overview instead.</p>
     */
    fun subDomainNames(dm: DomainModel): List<String> =
        ModelContent.includedClasses(dm)
            .map { nameOf(it) }
            .filter { it.isNotEmpty() }
            .distinct()
            .sorted()

    // -- the same three diagrams, as a graph the D3 panel draws ------------------

    /**
     * One diagram as a graph — its boxes and the connectors between them — <em>before</em> either
     * renderer draws it.
     *
     * <p>{@link #build} and its siblings turn the same content into PlantUML text (served as a
     * download); {@code UmlDiagramLayout#render} turns this graph into the
     * {@code {"layout":"uml","force":true,…}} payload the D3 panel draws and the reader can drag.  Both
     * read the <em>same</em> class list and the same collaboration list, so the picture and the text
     * cannot disagree about what the model contains — which is the whole point of assembling the content
     * here rather than in either renderer.</p>
     */
    data class Graph @JvmOverloads constructor(
        val title: String,
        val nodes: List<UmlDiagramLayout.Node>,
        val edges: List<UmlDiagramLayout.Edge>,
        /**
         * Whether each node is a *sub-domain* rather than a class — which is what tells the picture to draw
         * a **package** symbol instead of a class box, and to read the node's [attributes] as the list of
         * its classes rather than as a class's own members.
         *
         * <p>Carried on the graph, not inferred from the title, because the two diagrams share every other
         * field: a caller that had to match on a title would break the moment the wording changed.</p>
         */
        val packages: Boolean = false,
    )

    /** The whole model as a graph — what {@link #build} renders, which has no stored geometry of its own. */
    fun graph(dm: DomainModel): Graph {
        val included = ModelContent.includedClasses(dm)
        val edges = edgesOf(dm, included)
        return Graph(titleOf(dm, "whole model"), nodesOf(included, edges), edges)
    }

    /** The filtered model as a graph — what {@link #buildFiltered} renders; see it for what "filtered" means. */
    fun graphFiltered(dm: DomainModel): Graph {
        val included = ModelContent.filteredClasses(dm)
        val edges = edgesOf(dm, included)
        return Graph(titleOf(dm, "filtered model"), nodesOf(included, edges), edges)
    }

    /** One sub-domain as a graph — what {@link #buildForSubDomain} renders. */
    fun graphForSubDomain(dm: DomainModel, subDomainName: String?): Graph {
        val included = subDomainClasses(dm, subDomainName)
        val wanted = subDomainName?.trim() ?: ""
        val edges = edgesOf(dm, included)
        return Graph(
            titleOf(dm, if (wanted.isEmpty()) "sub-domain (unnamed)" else "sub-domain $wanted"),
            nodesOf(included, edges),
            edges,
        )
    }

    /**
     * The sub-domain overview as a graph — what {@link #buildSubDomainOverview} renders: one node per
     * sub-domain, and one edge per distinct cross-sub-domain relation, labelled with the number of
     * collaborations it aggregates.
     *
     * <p>Every node is in one band: an overview node <em>is</em> a sub-domain, so grouping the nodes
     * would turn the diagram's own content into whitespace.</p>
     *
     * <p>The graph is marked [Graph.getPackages()], so the picture draws each node as a UML <b>package</b>
     * rather than as a class box, and each node lists the classes of its sub-domain that take part in a
     * relation leaving it — the classes the connectors between packages belong to.  Each of those lines
     * also states the class row it stands for, so the picture can make a name in the package body a
     * click-through to that class's own page: a package is a list of rows, and the reader who clicks one
     * of them means the class, not the sub-domain.</p>
     */
    fun graphOverview(dm: DomainModel): Graph {
        val overview = overviewOf(dm)
        val nodes = overview.nodeIndex.keys.map { label ->
            // The node's `attributes` slot carries the package's **contents**: the classes of this
            // sub-domain that take part in a relation leaving it.  Those are the classes the connectors
            // between packages actually belong to, so the reader can see what an edge stands for without
            // opening the sub-domain's own diagram.
            //
            // The same lines are listed again as `contents`, each with its own `objectType` / `id` — the
            // pair the client links on.  The *package* itself carries none: it is a sub-domain, and a
            // click on the body means the class whose name was clicked.
            val contents = overview.outwardClasses[label].orEmpty().map { cls ->
                UmlDiagramLayout.Node.Content(cls.candidateName, cls.objectType, cls.id)
            }
            UmlDiagramLayout.Node(
                label,
                label,
                null,
                contents.map { it.name() },
                emptyList(),
                null,
                null,
                // A sub-domain is not a class, so it has no DDD identity to state — the stereotype is a
                // class box's own (see `nodesOf`).
                null,
                null,
                null,
                contents,
                // A sub-domain is a package, not a class, so it carries no reviewer icon — every line
                // of its body states its own class, and the icon is a class's own (see `nodesOf`).
                null,
                null,
                // A package lists no operations, so it has no operation line to split: its body lines are
                // its `contents`, each already carrying its own class row (see the `Node.Content` javadoc).
                emptyList(),
            )
        }
        val edges = overview.edges.entries.map { entry ->
            UmlDiagramLayout.Edge(
                entry.key.first,
                entry.key.second,
                UmlDiagramLayout.ASSOCIATION,
                entry.value.toString(),
                // The count is the *label*, so what it counts has to travel with the edge: the reader who
                // wants to know which classes two sub-domains lean on through points at the line and reads
                // these (see `overviewOf`).  A count and its explanation are built in the same pass, so they
                // cannot disagree about how many collaborations there are.
                overview.collaborationLines[entry.key].orEmpty().toList(),
            )
        }
        return Graph(titleOf(dm, "sub-domain overview"), nodes, edges, packages = true)
    }

    /**
     * The sub-domain overview: one node per sub-domain, one edge per distinct cross-sub-domain
     * relation.
     *
     * <p>Every material collaboration whose two ends sit in <em>different</em> sub-domains is
     * aggregated into a single edge, labelled with the number of collaborations it stands for — a
     * count rather than the verb, because one overview edge usually stands for several different
     * verbs and a multi-line label would defeat the point of an overview.  Edges inside one
     * sub-domain are omitted: they belong to that sub-domain's own diagram.</p>
     *
     * <p>A class with no sub-domain is drawn as one {@code Unassigned} node rather than dropped: after
     * the sub-domain pass there should be none, so the node's presence is itself the signal that the
     * partition is incomplete.</p>
     */
    fun buildSubDomainOverview(dm: DomainModel): String {
        val overview = overviewOf(dm)

        val code = PumlCode()
        for ((label, index) in overview.nodeIndex) {
            code.addLine("class \"$label\" as SD$index")
        }
        for ((pair, count) in overview.edges) {
            val from = overview.nodeIndex.getValue(pair.first)
            val to = overview.nodeIndex.getValue(pair.second)
            code.addLine("SD$from --> SD$to : $count")
        }
        code.asUml()
        return code.code
    }

    /**
     * The overview's content, before either renderer draws it: node label → position, undirected
     * edge → the number of collaborations it stands for, node label → the classes of that
     * sub-domain that take part in a relation leaving it, and undirected edge → the collaborations
     * themselves, one line each.
     *
     * <p>Shared by {@link #buildSubDomainOverview} (PlantUML) and {@link #graphOverview} (D3), so the
     * overview cannot aggregate its edges one way on paper and another on screen.</p>
     *
     * <p>An outward class is the {@link ClassCdd} row itself, not only its name: the D3 picture lists those
     * classes inside the package and makes each one a click-through to its own page, which needs the
     * row's id and Causeway object type.  The PlantUML form draws the names alone.</p>
     *
     * <p>{@code collaborationLines} is keyed the same way {@code edges} is, and is the answer to the question
     * the count raises but cannot answer: <em>which</em> collaborations is the edge standing for.  It is
     * filled in the same pass as the count, so the two always agree — one line per collaboration counted.</p>
     */
    private class Overview(
        val nodeIndex: LinkedHashMap<String, Int>,
        val edges: LinkedHashMap<Pair<String, String>, Int>,
        val outwardClasses: LinkedHashMap<String, List<ClassCdd>>,
        val collaborationLines: LinkedHashMap<Pair<String, String>, List<String>>,
    )

    private fun overviewOf(dm: DomainModel): Overview {
        val counts = OverviewCounts(ModelContent.includedClasses(dm))
        for (asc in ModelContent.materialCollaborations(dm)) {
            counts.add(asc)
        }
        return counts.overview()
    }

    /**
     * The overview as it is counted: which sub-domain each class belongs to, how many collaborations leave
     * one sub-domain for another, the classes that take part in them, and the line each collaboration reads
     * as.
     *
     * <p>Its own class because the four answers are built in <em>one</em> pass over the model's
     * collaborations, and the accumulators are what a reader of [overviewOf] would otherwise have to hold in
     * their head at once.  That pass is also the only place a collaboration's own row is in hand, which is
     * what lets a line name its ends from the rows themselves rather than from the two labels the edge is
     * keyed by — and counting an edge and explaining it in one pass is what keeps a count and the list of
     * what it counts from disagreeing.</p>
     *
     * <p>An `inner` class only so it can read the outer class's helpers ([endsWithin], [UNASSIGNED]); it
     * holds no state of its own beyond the count.</p>
     */
    private inner class OverviewCounts(included: List<ClassCdd>) {

        private val inModel = included.toSet()

        // Node label -> its position, in first-appearance order, so the diagram is deterministic.
        private val nodeIndex = LinkedHashMap<String, Int>()

        // Undirected edge (an association has no direction in the model) -> how many it stands for.
        // The pair is ordered by node position, so an edge is always drawn from the earlier node.
        private val edges = LinkedHashMap<Pair<String, String>, Int>()

        // Node label -> the classes of that sub-domain that take part in a relation leaving it, keyed by
        // class name so a class that reaches out along two relations is listed once.
        private val outwardClasses = LinkedHashMap<String, LinkedHashMap<String, ClassCdd>>()

        // Undirected edge -> what the count on that edge stands for, one line per collaboration counted.
        // A reader who sees "7" between two packages cannot tell which seven relations it means; this is
        // the list the connector's infobox prints, built in the same pass as the count so the two agree.
        private val collaborationLines = LinkedHashMap<Pair<String, String>, MutableList<String>>()

        init {
            for (cls in included) {
                val label = labelOf(cls)
                if (!nodeIndex.containsKey(label)) {
                    nodeIndex[label] = nodeIndex.size
                }
            }
        }

        /**
         * Counts one collaboration, unless it stays inside one sub-domain — then it belongs to that
         * sub-domain's own diagram, not to the overview — or has an end the diagram does not draw.
         */
        fun add(asc: CollaboratorCdd) {
            val (source, target) = endsWithin(asc, inModel) ?: return
            val from = labelOf(source)
            val to = labelOf(target)
            if (from == to) return
            val key = if (nodeIndex.getValue(from) <= nodeIndex.getValue(to)) from to to else to to from
            edges.merge(key, 1) { a, b -> a + b }
            // The same key the count is filed under, so the line and its explanation are one pass and
            // cannot drift apart.  The list is built here rather than derived later because only here is
            // the collaboration's own row (`asc`) in hand.
            collaborationLines.getOrPut(key) { mutableListOf() } += collaborationLine(asc, source, target)
            addOutwardClass(from, source)
            addOutwardClass(to, target)
        }

        /** The counted overview, its lists sorted — see [overviewOf] for what each one is. */
        fun overview(): Overview {
            // Sorted, so the list a package draws does not follow the model's collaboration order.
            val outwardClassList = LinkedHashMap<String, List<ClassCdd>>()
            for ((label, rows) in outwardClasses) {
                outwardClassList[label] = rows.values.sortedBy { it.candidateName }
            }
            // Sorted too, for the same reason: the order the model happens to list its collaborations in
            // is not something the reader can see, and an infobox that reorders between runs reads as a bug.
            val collaborationLineList = LinkedHashMap<Pair<String, String>, List<String>>()
            for ((key, lines) in collaborationLines) {
                collaborationLineList[key] = lines.sorted()
            }
            return Overview(nodeIndex, edges, outwardClassList, collaborationLineList)
        }

        /**
         * Records that `cls` is one of `node`'s outward classes; a nameless class is skipped, and a class
         * that reaches out along two relations is recorded once.
         */
        private fun addOutwardClass(node: String, cls: ClassCdd) {
            val name = cls.candidateName
            if (name.isNullOrEmpty()) return
            outwardClasses.getOrPut(node) { LinkedHashMap() }.putIfAbsent(name, cls)
        }

        /**
         * The overview node a class contributes to: its sub-domain — with the strategic classification
         * when one has been decided — or the single {@code Unassigned} node.
         */
        private fun labelOf(cls: ClassCdd): String {
            val name = nameOf(cls)
            if (name.isEmpty()) return UNASSIGNED
            val classification = cls.subDomain?.classification
            return if (classification == null || classification == SubDomainClassification.UNCLASSIFIED) {
                name
            } else {
                "$name ($classification)"
            }
        }

        /**
         * One counted collaboration as a single line — {@code "Source owns Target"}, the ends named exactly
         * as the boxes and package content lines are, so a reader can match the line to what they see.
         *
         * <p>{@code asc.label()} is the model's own verb ("owns", "is a") and is absent for some rows, in
         * which case the relation is stated with {@code "->"} rather than invented.  The ends are taken from
         * the collaboration's own rows, not from the two labels the edge is keyed by, so a line can never
         * read {@code "A -> A"} because two sub-domains happen to name a class the same way.</p>
         */
        private fun collaborationLine(asc: CollaboratorCdd, source: ClassCdd, target: ClassCdd): String {
            val verb = asc.label()?.takeIf { it.isNotBlank() } ?: "->"
            return "${source.candidateName} $verb ${target.candidateName}"
        }
    }

    // -- assembling a class diagram's graph --------------------------------------

    /** One sub-domain's included classes, matched case-insensitively on the sub-domain's name. */
    private fun subDomainClasses(dm: DomainModel, subDomainName: String?): List<ClassCdd> {
        val wanted = subDomainName?.trim() ?: ""
        return ModelContent.includedClasses(dm).filter { nameOf(it).equals(wanted, ignoreCase = true) }
    }

    /**
     * The boxes of a class diagram.
     *
     * <p>Ordered by sub-domain, and within a band packed by collaboration: the layout engine starts a new
     * band whenever a node's group changes (see {@code UmlDiagramLayout#place}), so the sub-domain order is
     * what turns a model's sub-domains into visible blocks — and, being a function of the model alone, it
     * is also what makes the picture reproducible.</p>
     *
     * <p>Each band is then reordered by collaboration ([orderByConnectivity]): the layout engine fills its
     * grid row by row <em>in this order</em>, so two classes that sit next to each other in the list land
     * in neighbouring columns.  Alphabetical order ignores that — a class and its collaborator whose names
     * begin with different letters land in different columns, and the connector between them runs across
     * every box in between.  The bands themselves keep their order, so the picture is the same blocks as
     * before, with their contents packed by collaboration.</p>
     *
     * <p>A class with no name is dropped rather than drawn as an unnamed box: {@link #render} skips it
     * for the same reason, and an edge could not be attached to it anyway.</p>
     *
     * <p>Each box also states the row it stands for (its {@code id} and its Causeway {@code objectType}),
     * so the picture can make the class name a click-through to that class's own page — the
     * {@code ClassCdd} the reviewer works with, not just a name in a drawing.</p>
     */
    private fun nodesOf(
        included: List<ClassCdd>,
        edges: List<UmlDiagramLayout.Edge>,
    ): List<UmlDiagramLayout.Node> {
        // The classes a method's argument or return type can name — built once, the way the argument-type
        // edges match a type to a class (trimmed, case-insensitively), so a type and an edge agree about
        // which class a name means.
        val classesByName = classesByName(included)
        return orderByConnectivity(
            included
                .filter { !it.candidateName.isNullOrEmpty() }
                .sortedWith(compareBy({ nameOf(it) }, { it.candidateName })),
            edges,
        )
            .map {
                // Each operation line, split so the method name and each argument type can be their own
                // click-through.  The plain strings the geometry reads are the pieces concatenated, so the
                // box is sized for exactly the line the client draws.
                val methods = methodLines(it, classesByName)
                UmlDiagramLayout.Node(
                    it.candidateName,
                    it.candidateName,
                    nameOf(it),
                    // The compartments and the archetype are what the D3 picture draws and the PDF always
                    // did; the lines are the export's own rendering, so the two cannot disagree about
                    // what a class contains.
                    it.approvedAttributeLines(),
                    methods.map { line -> line.text() },
                    it.classType.label,
                    it.classType.cssColor,
                    // The DDD identity the class was classified as, drawn as a `<<stereotype>>` above the
                    // name.  Read off the row's own `dddArchetype` (suggested during ingestion), so the
                    // picture and the classifier cannot disagree.
                    it.dddArchetype.label,
                    // The row this box *is*: the picture makes a class name a click-through to the
                    // class's own page.  `objectType` is read back from `@Named` (not derived from the
                    // class name), because it is what the `/wicket/object/<objectType>:<id>` URL needs.
                    it.id,
                    it.objectType,
                    // The reviewer's semantic icon, drawn in the name compartment.  The pair travels
                    // together — the FontAwesome name (the glyph's tooltip) and the glyph's hex
                    // codepoint — and both are null until a reviewer assigns one, so a class with no
                    // icon simply draws none.
                    it.icon?.faName,
                    it.icon?.glyphHex(),
                    // The same operation lines, split — so the picture can make a method name and each
                    // argument type a link, which the plain string above could not.
                    methods,
                )
            }
    }

    /**
     * The diagram's classes keyed by name — trimmed and case-insensitively, the way the filter and the
     * argument-type edges match a name to a class.  The first row wins, so a name two classes share is one
     * target rather than a coin toss.
     */
    private fun classesByName(included: List<ClassCdd>): Map<String, ClassCdd> {
        val byName = HashMap<String, ClassCdd>()
        for (cls in included) {
            val name = cls.candidateName
            if (!name.isNullOrEmpty()) {
                byName.putIfAbsent(name.trim().lowercase(Locale.ROOT), cls)
            }
        }
        return byName
    }

    /**
     * One class's approved operations, each split into the pieces the picture draws.
     *
     * <p>The pieces exist so a method name and each argument type can be their own click-through — a method
     * name is a reference to the operation row itself, and an argument type to the class it names — which a
     * single rendered string could not be.</p>
     */
    private fun methodLines(
        cls: ClassCdd,
        classesByName: Map<String, ClassCdd>,
    ): List<UmlDiagramLayout.MethodLine> =
        cls.approvedResponsibilities().map { operation -> methodLine(operation, classesByName) }

    /**
     * One operation as the pieces the picture draws, cut from the export's own rendering
     * ({@code ResponsibilityCdd#toPlantUmlString()}) so the pieces concatenate back to exactly that line —
     * which is what keeps the geometry (which reads the plain string) and the drawing (which reads the
     * pieces) from disagreeing about what the line says.
     *
     * <p>The method name opens its own row (the operation's page); a parameter is its own name and its type
     * (the type a link when it names a class in this diagram); the return type is a link on the same rule.
     * Punctuation, a parameter's name, and a type that names no class ({@code void}, a primitive) are
     * plain.</p>
     */
    private fun methodLine(
        operation: ResponsibilityCdd,
        classesByName: Map<String, ClassCdd>,
    ): UmlDiagramLayout.MethodLine {
        val line = operation.toPlantUmlString()
        val open = line.indexOf('(')
        val close = line.lastIndexOf(')')
        if (open < 0 || close < open) {
            // Not a signature the export produced (a hand-built or detached instance) — drawn as one plain
            // piece rather than mis-split.
            return UmlDiagramLayout.MethodLine(
                listOf(UmlDiagramLayout.MethodLine.Segment(line)),
            )
        }
        val pieces = ArrayList<UmlDiagramLayout.MethodLine.Segment>()
        // The method name is a reference to the operation row itself — not the class the box stands for.
        // `objectType` is read back from `@Named`, as a box's own is, because it is what the URL needs.
        pieces.add(
            UmlDiagramLayout.MethodLine.Segment(
                line.substring(0, open), operation.objectType, operation.id,
            ),
        )
        pieces.add(UmlDiagramLayout.MethodLine.Segment("("))
        var separator = ""
        for (parameter in operation.approvedParameters()) {
            // The separator belongs to the parameter *after* the first, so no empty piece opens the list.
            if (separator.isNotEmpty()) {
                pieces.add(UmlDiagramLayout.MethodLine.Segment(separator))
            }
            separator = ", "
            // Split the parameter's own rendering at its first ": " — so the piece before it is exactly
            // what the export wrote (a null type stays the export's "null" rather than becoming empty).
            val rendered = parameter.toPlantUmlString()
            val colon = rendered.indexOf(": ")
            if (colon < 0) {
                pieces.add(UmlDiagramLayout.MethodLine.Segment(rendered))
            } else {
                pieces.add(UmlDiagramLayout.MethodLine.Segment(rendered.substring(0, colon + 2)))
                pieces.add(typeSegment(rendered.substring(colon + 2), classesByName))
            }
        }
        pieces.add(UmlDiagramLayout.MethodLine.Segment(")"))
        // The return type, when the export wrote one: it follows the closing parenthesis as ": Ret".  A
        // `void` (or blank) return type is written by nobody, so the line simply ends at the `)`.
        val tail = line.substring(close + 1)
        if (tail.isNotEmpty()) {
            pieces.add(UmlDiagramLayout.MethodLine.Segment(": "))
            pieces.add(typeSegment(tail.removePrefix(": "), classesByName))
        }
        return UmlDiagramLayout.MethodLine(pieces)
    }

    /**
     * An argument or return type as a piece: a link to the class it names when that class is in the
     * diagram, and plain text when it is not — a primitive, {@code void}, or a type the model never
     * modelled as a class.  The text is the export's own, so the piece never renames what the line says.
     */
    private fun typeSegment(
        type: String,
        classesByName: Map<String, ClassCdd>,
    ): UmlDiagramLayout.MethodLine.Segment {
        val target = if (type.isBlank()) null else classesByName[type.trim().lowercase(Locale.ROOT)]
        return if (target == null) {
            UmlDiagramLayout.MethodLine.Segment(type)
        } else {
            UmlDiagramLayout.MethodLine.Segment(type, target.objectType, target.id)
        }
    }

    /**
     * Reorders the classes <em>inside each sub-domain band</em> so that classes which collaborate end up
     * adjacent in the list, which is the order the layout engine reads.
     *
     * <p>{@code UmlDiagramLayout#place} fills its grid row by row in this order, so two classes one
     * position apart land in neighbouring columns — the distance between two boxes in the picture is, to
     * a first approximation, the distance between their positions in this list.  Alphabetical order
     * ignores that: a class and its collaborator whose names begin with different letters land in
     * different columns, so the connector between them runs across every box in between, and crosses
     * every connector that does the same.  Packing collaborators together is what shortens those
     * connectors and removes those crossings.</p>
     *
     * <p>Only the order <em>inside</em> a band changes.  The bands stay contiguous and in their own
     * order, so a sub-domain is still one visible block — and only edges whose <em>both</em> ends are in
     * the band are used, because an edge leaving the band cannot be shortened by reordering either end
     * within its own band (that is the client's force layout's job).</p>
     */
    private fun orderByConnectivity(
        sorted: List<ClassCdd>,
        edges: List<UmlDiagramLayout.Edge>,
    ): List<ClassCdd> = sorted
        // `sorted` is already grouped by sub-domain, so `groupBy` yields the bands in their own order and
        // contiguity is preserved by construction.
        .groupBy { nameOf(it) }
        .values
        .flatMap { band -> orderBand(band, edges) }

    /**
     * One band's classes, ordered by <b>Reverse Cuthill–McKee</b>.
     *
     * <p>RCM is the classic ordering for keeping the non-zeros of a sparse matrix near its diagonal: a
     * breadth-first walk, each vertex expanding into its lowest-degree unvisited neighbour first, and the
     * resulting order reversed.  For vertices that a layout engine will wrap into a grid — which is what
     * {@code UmlDiagramLayout#place} does with this order — that is exactly the property wanted:
     * connected vertices end up a small number of positions apart, so their connector is short and
     * crosses little.</p>
     *
     * <p>The walk starts at a lowest-degree vertex and every tie is broken by name, so the result is a
     * function of the model alone: the seed stays reproducible, which is what the offline guardrails
     * rely on.</p>
     */
    private fun orderBand(
        band: List<ClassCdd>,
        edges: List<UmlDiagramLayout.Edge>,
    ): List<ClassCdd> {
        val names = band.map { it.candidateName }
        val present = names.toSet()
        // Undirected adjacency inside the band: a collaboration has no direction for this purpose, and a
        // second collaboration between the same two classes must not count twice towards a degree.
        val neighbours = HashMap<String, MutableSet<String>>()
        for (edge in edges) {
            val source = edge.source()
            val target = edge.target()
            if (source == target || source !in present || target !in present) continue
            neighbours.getOrPut(source) { LinkedHashSet() }.add(target)
            neighbours.getOrPut(target) { LinkedHashSet() }.add(source)
        }
        val degree = { name: String -> neighbours[name]?.size ?: 0 }
        val lowestDegreeFirst = compareBy<Pair<String, Int>>({ it.second }, { it.first })

        val visited = HashSet<String>()
        val walk = ArrayList<String>(names.size)
        for (seed in names.map { it to degree(it) }.sortedWith(lowestDegreeFirst)) {
            if (!visited.add(seed.first)) continue
            val queue = ArrayDeque<String>()
            queue.addLast(seed.first)
            while (queue.isNotEmpty()) {
                val name = queue.removeFirst()
                walk.add(name)
                val next = (neighbours[name] ?: emptySet())
                    .filter { it !in visited }
                    .map { it to degree(it) }
                    .sortedWith(lowestDegreeFirst)
                    .map { it.first }
                for (neighbour in next) {
                    if (visited.add(neighbour)) queue.addLast(neighbour)
                }
            }
        }

        // RCM's reversal: the walk starts at the *fringe* of each component, so reversing it starts at
        // the dense middle and walks outwards, which is the end that lands neighbours closest together.
        val rank = walk.asReversed().withIndex().associate { (position, name) -> name to position }
        // `sortedWith` is stable, so two classes sharing a name (a duplicate row) keep their order.
        return band.sortedWith(
            compareBy({ rank[it.candidateName] ?: Int.MAX_VALUE }, { it.candidateName }),
        )
    }

    /**
     * The two ends of a collaboration that is drawn in a diagram, or {@code null} when it is not drawn
     * there: <b>both</b> of its ends must be classes the diagram contains.
     *
     * <p>An edge to a class outside it — a sub-domain boundary, or a class the review did not include — is
     * dropped rather than drawn into empty space, and a collaboration with no stated end is not drawn at
     * all.  One rule for all three diagrams: "wholly inside" is the same question in the picture
     * ([edgesOf]), in the text ([render]) and in the overview ([overviewOf]).</p>
     */
    private fun endsWithin(asc: CollaboratorCdd, inModel: Set<ClassCdd>): Pair<ClassCdd, ClassCdd>? {
        val source = asc.source ?: return null
        val target = asc.target ?: return null
        return if (inModel.contains(source) && inModel.contains(target)) source to target else null
    }

    /**
     * The connectors of a class diagram: the model's material collaborations wholly inside it, in the order
     * the model lists them, followed by the dependency connectors its operations' argument types imply.
     *
     * <p>The argument-type connectors are what stop a class the model only *uses* as a parameter from
     * floating: the filtered view keeps such a class ({@link ModelContent#filteredClasses}) so its box is
     * drawn, but a parameter is not a collaboration, so nothing joined that box to the class that uses it.</p>
     */
    private fun edgesOf(dm: DomainModel, included: List<ClassCdd>): List<UmlDiagramLayout.Edge> {
        val inModel = included.toSet()
        val collaborations = ModelContent.materialCollaborations(dm).mapNotNull { edgeOf(it, inModel) }
        return collaborations + argumentTypeEdges(dm, included, collaborations)
    }

    /**
     * The dependency connectors an operation's <b>argument types</b> imply: one for each pair of a class
     * and an argument-type class its approved operations take.
     *
     * <p>The filtered view keeps a class the model only uses as an argument type
     * ({@link ModelContent#filteredClasses}) — the operation's signature renders the parameter, so the
     * class is part of the model — but a parameter is not a collaboration, so nothing joined that box to
     * the class that uses it.  It was drawn, and floating.  This reads the same "used as an argument type"
     * the filter reads, from the same list — the model's own approved operations and their approved
     * parameters ({@code model.responsibilityList} → {@link ResponsibilityCdd#approvedParameters()}) — and
     * joins the two ends with a UML <b>dependency</b>, the notation for "uses", labelled with the
     * operation's own name.</p>
     *
     * <p>An operation with no owning class, or one whose owning class is not in this diagram, is skipped;
     * so is an argument type that names no class in the diagram, and a pair already joined by a
     * collaboration.  The picture gains a line only where one is missing.  The pair is undirected for that
     * check: a class related to another in either direction does not need a second line.  The class names
     * are matched as the filter matches them — trimmed and case-insensitively.</p>
     */
    private fun argumentTypeEdges(
        dm: DomainModel,
        included: List<ClassCdd>,
        collaborations: List<UmlDiagramLayout.Edge>,
    ): List<UmlDiagramLayout.Edge> {
        val byName = HashMap<String, ClassCdd>()
        for (cls in included) {
            val name = cls.candidateName
            if (!name.isNullOrEmpty()) {
                byName.putIfAbsent(name.trim().lowercase(Locale.ROOT), cls)
            }
        }
        val joined = HashSet<String>()
        for (edge in collaborations) {
            joined.add(pairKey(edge.source(), edge.target()))
        }
        val emitted = HashSet<String>()
        val edges = ArrayList<UmlDiagramLayout.Edge>()
        for (operation in dm.responsibilityList ?: emptyList()) {
            if (operation == null || !operation.isApproved) continue
            val from = operation.classCdd?.candidateName ?: continue
            if (from.isEmpty() || !byName.containsKey(from.trim().lowercase(Locale.ROOT))) continue
            for (parameter in operation.approvedParameters()) {
                val type = parameter.type ?: continue
                val target = byName[type.trim().lowercase(Locale.ROOT)]?.candidateName ?: continue
                if (target.isEmpty() || target == from) continue
                val key = pairKey(from, target)
                if (key in joined || !emitted.add(key)) continue
                edges.add(
                    UmlDiagramLayout.Edge(
                        from, target, UmlDiagramLayout.DEPENDENCY, operation.candidateName ?: "",
                    ),
                )
            }
        }
        return edges
    }

    /** An undirected key for a pair of node ids, so a relation in either direction reads the same. */
    private fun pairKey(a: String, b: String): String = if (a <= b) "$a\u0000$b" else "$b\u0000$a"

    /**
     * One material collaboration as an edge, or {@code null} when it is not wholly inside the diagram.
     *
     * <p>The collaboration's [AssociationType] is mapped to the UML **notation** the picture draws, which
     * is not one-to-one: a generalization and an implementation are both is-a edges and draw the same
     * arrow, while a dependency, an aggregation and a composition each get their own symbol.  Before this
     * mapping the picture collapsed everything that was not an is-a edge to a plain grey line, so a
     * `Report .> User` (dependency) and a `Report -> User` (association) were the same drawing — the model
     * recorded the distinction and the reader could not see it.</p>
     */
    private fun edgeOf(asc: CollaboratorCdd, inModel: Set<ClassCdd>): UmlDiagramLayout.Edge? {
        val (source, target) = endsWithin(asc, inModel) ?: return null
        val from = source.candidateName ?: return null
        val to = target.candidateName ?: return null
        if (from.isEmpty() || to.isEmpty()) return null
        // The model states a generalization from the sub-class to the super-class, while
        // UmlDiagramLayout reads an edge the way its arrow reads: from the super-class.  The swap is
        // what lets PortLayout merge the group into one trunk on the super-class's own edge.
        //
        // An implementation — `implements`, PlantUML's dashed realization — is an is-a edge too and is read
        // the same way, so the D3 picture seeds the implementing class below the interface and draws the
        // arrowhead, where a plain association drew a grey line that said nothing about hierarchy.  The PDF
        // keeps the dashed distinction: it renders from `asc.toPlantUmlString()`, not from this mapping.
        //
        // Every other kind keeps the model's own direction (source -> target): the diamond of an
        // aggregation or a composition sits at the *whole*, which the model records as the source, and a
        // dependency points from the user at what it uses.
        return when (asc.type) {
            AssociationType.GENERALIZATION, AssociationType.IMPLEMENTATION ->
                UmlDiagramLayout.Edge(to, from, UmlDiagramLayout.GENERALIZATION, asc.label())
            AssociationType.DEPENDENCY ->
                UmlDiagramLayout.Edge(from, to, UmlDiagramLayout.DEPENDENCY, asc.label())
            AssociationType.AGGREGATION ->
                UmlDiagramLayout.Edge(from, to, UmlDiagramLayout.AGGREGATION, asc.label())
            AssociationType.COMPOSITION ->
                UmlDiagramLayout.Edge(from, to, UmlDiagramLayout.COMPOSITION, asc.label())
            // A plain association, and a SYNONYM the synthesis left behind — which is a defect rather than
            // a relation (ModelSynthesis rejects it), so it is drawn as the plain line it would have been.
            else -> UmlDiagramLayout.Edge(from, to, UmlDiagramLayout.ASSOCIATION, asc.label())
        }
    }

    /** The title of a diagram: the model it was drawn from, and which view of it this is. */
    private fun titleOf(dm: DomainModel, view: String): String = "${dm.title()} — $view"

    /**
     * Renders one diagram: the given classes, then the model's material edges between two of them.
     *
     * <p>Edges are read from the model's collaboration list rather than from the classes, so an
     * association is drawn exactly once whichever end owns it — and an edge to a class that is not in
     * this diagram is dropped ([endsWithin]), the same rule the picture applies.</p>
     */
    private fun render(dm: DomainModel, included: List<ClassCdd>): String {
        val code = PumlCode()
        val inModel = included.toSet()
        for (cls in included) {
            val rendered: String = cls.toPlantUmlString() ?: ""
            if (rendered.isNotEmpty()) {
                code.add(rendered)
            }
        }
        for (asc in ModelContent.materialCollaborations(dm)) {
            if (endsWithin(asc, inModel) == null) continue
            val rendered: String = asc.toPlantUmlString() ?: ""
            if (rendered.isNotEmpty()) {
                code.addCollaborator(rendered)
            }
        }
        code.asUml()
        return code.code
    }

    /** The class's sub-domain name, or {@code ""} when it has none (or the sub-domain is unnamed). */
    private fun nameOf(cls: ClassCdd): String {
        val subDomain = cls.subDomain ?: return ""
        return subDomain.name ?: ""
    }

    private companion object {
        /** Label of the overview node that collects classes with no sub-domain. */
        const val UNASSIGNED = "Unassigned"
    }
}
