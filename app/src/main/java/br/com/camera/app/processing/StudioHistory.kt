package br.com.camera.app.processing

import br.com.camera.app.model.EnhancementRecipe
import kotlin.math.abs

data class StudioEditSnapshot(
    val recipe: EnhancementRecipe = EnhancementRecipe(),
    val lutCubeText: String? = null,
    val lutName: String? = null,
    val lutIntensity: Float = 1f
) {
    fun sameContentAs(other: StudioEditSnapshot): Boolean =
        recipe == other.recipe &&
            lutCubeText == other.lutCubeText &&
            lutName == other.lutName &&
            abs(lutIntensity - other.lutIntensity) < 0.0001f
}

class StudioHistory(
    initial: StudioEditSnapshot = StudioEditSnapshot(),
    private val maxSize: Int = 25
) {
    private val stack = ArrayDeque<StudioEditSnapshot>().apply { addLast(initial) }
    private var index = 0

    val current: StudioEditSnapshot get() = stack[index]
    val canUndo: Boolean get() = index > 0
    val canRedo: Boolean get() = index < stack.lastIndex
    val size: Int get() = stack.size

    fun push(snapshot: StudioEditSnapshot) {
        if (snapshot.sameContentAs(stack[index])) return
        while (stack.lastIndex > index) stack.removeLast()
        stack.addLast(snapshot)
        if (stack.size > maxSize) stack.removeFirst()
        index = stack.lastIndex
    }

    fun undo(): StudioEditSnapshot? {
        if (!canUndo) return null
        index--
        return stack[index]
    }

    fun redo(): StudioEditSnapshot? {
        if (!canRedo) return null
        index++
        return stack[index]
    }

    fun reset(snapshot: StudioEditSnapshot = StudioEditSnapshot()) {
        stack.clear()
        stack.addLast(snapshot)
        index = 0
    }
}
