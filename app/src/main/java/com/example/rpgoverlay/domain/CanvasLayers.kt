package com.example.rpgoverlay.domain

/** Editing state only. All fields still participate in recognition and storage. */
class CanvasLayers {
    private val hidden = mutableSetOf<String>()
    fun hide(id: String) { hidden.add(id) }
    fun show(id: String) { hidden.remove(id) }
    fun showAll() = hidden.clear()
    fun hiddenFields(root: Area) = root.children.orEmpty().filter { it.id in hidden }
    fun visibleFields(root: Area, selected: String) = root.children.orEmpty()
        .filterNot { it.id in hidden }.sortedBy { it.id == selected }
    fun visibleLinks(root: Area) = root.connections().filterNot { it.a in hidden || it.b in hidden }
}
