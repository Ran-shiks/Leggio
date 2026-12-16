package app.leggio.test

import app.leggio.AppContainer
import app.leggio.core.port.AnnotationRepository
import app.leggio.core.service.AnnotationService
import app.leggio.data.DataModule

/*
 * Test-side adapters so the suite compiles before the T2 app code exists (the design notes, "T2 additions").
 * Once AppContainer.annotations and DataModule.annotations exist as real members, Kotlin resolves
 * `container.annotations` to the member and these extensions are simply unused.
 */

private fun Any.member(name: String): Any =
    try {
        javaClass.getMethod("get" + name.replaceFirstChar { it.uppercase() }).invoke(this)!!
    } catch (e: NoSuchMethodException) {
        throw AssertionError("${javaClass.simpleName}.$name is not implemented yet (T2 seam, see the design notes)", e)
    }

val AppContainer.annotations: AnnotationService get() = member("annotations") as AnnotationService

val DataModule.annotations: AnnotationRepository get() = member("annotations") as AnnotationRepository
