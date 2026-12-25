package br.com.camera.app.processing

import br.com.camera.app.model.EnhancementRecipe

/** Undo/redo stack for Studio recipes (max 25 states). */
class RecipeHistory(initial: EnhancementRecipe = EnhancementRecipe(), private val maxSize: Int = 25) {
    private val stack = ArrayDeque<EnhancementRecipe>().apply { addLast(initial) }
    private var index = 0

    val current: EnhancementRecipe get() = stack[index]
    val canUndo: Boolean get() = index > 0
    val canRedo: Boolean get() = index < stack.lastIndex
    val size: Int get() = stack.size

    fun push(recipe: EnhancementRecipe) {
        if (recipe == stack[index]) return
        while (stack.lastIndex > index) stack.removeLast()
        stack.addLast(recipe)
        if (stack.size > maxSize) stack.removeFirst()
        index = stack.lastIndex
    }

    fun undo(): EnhancementRecipe? {
        if (!canUndo) return null
        index--
        return stack[index]
    }

    fun redo(): EnhancementRecipe? {
        if (!canRedo) return null
        index++
        return stack[index]
    }

    fun reset(recipe: EnhancementRecipe = EnhancementRecipe()) {
        stack.clear()
        stack.addLast(recipe)
        index = 0
    }
}
