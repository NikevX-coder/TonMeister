package com.tonmeister.domain.library

/**
 * Carpetas del dispositivo que forman la biblioteca. Elegir una incluye sus subcarpetas.
 * Sin ninguna elegida no se filtra: así la biblioteca nunca queda vacía por un ajuste a medias.
 */
data class FolderFilter(val onlySelected: Boolean = false, val selected: Set<String> = emptySet()) {
    val active get() = onlySelected && selected.isNotEmpty()

    fun accepts(folder: String) = !active || covers(folder)

    /** Elegida directamente o por medio de una carpeta superior. */
    fun covers(folder: String) = selected.any { folder == it || folder.startsWith("$it/") }

    fun with(folder: String, include: Boolean) = copy(
        selected = if (include) selected.filterNot { it.startsWith("$folder/") }.toSet() + folder else selected - folder,
    )
}

data class FolderNode(val path: String, val depth: Int, val trackCount: Int, val hasChildren: Boolean) {
    val name get() = path.substringAfterLast('/')
}

/** Convierte carpetas con música en un árbol que incluye sus carpetas superiores. */
class FolderTree(folders: Map<String, Int>) {
    private val totals = sortedMapOf<String, Int>(String.CASE_INSENSITIVE_ORDER.thenBy { it })
    private val children = HashMap<String, MutableSet<String>>()

    init {
        for ((folder, count) in folders) {
            var path = folder
            while (true) {
                totals.merge(path, count, Int::plus)
                val parent = path.substringBeforeLast('/', "")
                if (parent.isEmpty()) break
                children.getOrPut(parent) { hashSetOf() } += path
                path = parent
            }
        }
    }

    val roots: List<String> get() = totals.keys.filter { '/' !in it }

    /** Nodos visibles, en orden, según las carpetas desplegadas. */
    fun visible(expanded: Set<String>): List<FolderNode> = buildList {
        fun add(path: String, depth: Int) {
            val below = children[path].orEmpty()
            add(FolderNode(path, depth, totals.getValue(path), below.isNotEmpty()))
            if (path in expanded) below.sortedWith(String.CASE_INSENSITIVE_ORDER).forEach { add(it, depth + 1) }
        }
        roots.forEach { add(it, 0) }
    }
}
