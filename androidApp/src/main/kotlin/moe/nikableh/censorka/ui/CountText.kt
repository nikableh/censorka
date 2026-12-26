package moe.nikableh.censorka.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import moe.nikableh.censorka.theme.FORM_SLIDE_MILLIS
import moe.nikableh.censorka.theme.StandardEasing
import moe.nikableh.censorka.theme.formChange

/**
 * A sentence with a count in it. A new count comes in from above as the old one leaves below. The words that change with
 * it, as "draft" and "drafts" do, cross fade in place, and the ones after them move over with the width.
 */
@Composable
internal fun CountText(
    sentence: String,
    modifier: Modifier = Modifier,
) {
    val words = sentence.split(' ')
    // One text for TalkBack, since two counts are there while they change
    FlowRow(modifier.clearAndSetSemantics { text = AnnotatedString(sentence) }) {
        words.forEachIndexed { index, word ->
            AnimatedContent(
                targetState = if (index == words.lastIndex) word else "$word ",
                transitionSpec = { if (targetState.any(Char::isDigit)) formChange(down = true) else wordChange() },
                label = "word",
            ) { Text(it) }
        }
    }
}

private fun wordChange(): ContentTransform {
    val fade = tween<Float>(FORM_SLIDE_MILLIS, easing = StandardEasing)
    return ContentTransform(
        targetContentEnter = fadeIn(fade),
        initialContentExit = fadeOut(fade),
        sizeTransform = SizeTransform(clip = false) { _, _ -> tween(FORM_SLIDE_MILLIS, easing = StandardEasing) },
    )
}
