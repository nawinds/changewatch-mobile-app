package ru.nawinds.changewatch

import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import ru.nawinds.changewatch.resources.Res
import ru.nawinds.changewatch.resources.message_with_detail

internal class UiMessage(private val resource: StringResource, private vararg val arguments: Any) {
    fun withDetail(detail: String?): UiMessage =
        if (detail == null) this else UiMessage(Res.string.message_with_detail, this, detail)

    @Composable
    fun resolve(): String {
        if (arguments.isEmpty()) return stringResource(resource)
        val values = arguments.map { if (it is UiMessage) it.resolve() else it }
        return stringResource(resource, *values.toTypedArray())
    }
}
