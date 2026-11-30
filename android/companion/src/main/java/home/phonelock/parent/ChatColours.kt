package home.phonelock.parent

import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.BreakIterator
import java.util.Locale

/*
 * The family chat's colours for people (docs/chat.md): the child in blue, and each parent in the colour their
 * colour number picks (ChatPerson.n, given by the phone). The lock app uses the same hues in the same order
 * (ScreenStyle.PEOPLE), so a parent looks the same on the child's phone and every parent's.
 */

/** One person's hue: [onDark] for dark backgrounds (the lock app's tone), [onLight] for light ones. */
private data class Hue(val onDark: Color, val onLight: Color)

/** The parents' hues, by colour number: number 1 is the first, and they repeat after the last. */
private val PEOPLE = listOf(
    Hue(Color(0xFFFF8A80), Color(0xFFB3261E)), // coral
    Hue(Color(0xFFFFD54F), Color(0xFF7A5900)), // amber
    Hue(Color(0xFF81C784), Color(0xFF2E7D32)), // green
    Hue(Color(0xFFCE93D8), Color(0xFF7B1FA2)), // purple
    Hue(Color(0xFF4DD0E1), Color(0xFF00737F)), // teal
    Hue(Color(0xFFF48FB1), Color(0xFFAD1457)), // pink
    Hue(Color(0xFFFFAB91), Color(0xFFB34700)), // orange
    Hue(Color(0xFFC5E1A5), Color(0xFF4F7A1E)), // lime
)

/** The child's hue, the lock app's accent, which no parent's is. */
private val CHILD = Hue(Color(0xFF78AAFF), Color(0xFF1F5BC4))

/** A person's colours in the chat: [accent] for their name and seen dot, [onAccent] for text on it, [bubble] behind their messages. */
internal data class ChatColour(val accent: Color, val onAccent: Color, val bubble: Color)

/**
 * [from]'s colours in [thread] ("phone" for the child), in the current light or dark theme; null for a parent
 * whose colour number this app hasn't learnt yet (an older phone, or before the first sync), who keeps the
 * neutral colours.
 */
@Composable
internal fun chatColour(from: String, thread: ChatThread): ChatColour? {
    val hue = if (from == ChatThread.PHONE) {
        CHILD
    } else {
        val n = thread.colourOf(from)
        if (n <= 0) return null
        PEOPLE[(n - 1) % PEOPLE.size]
    }
    // AppTheme follows the system's dark mode, so this matches the scheme in use.
    val dark = isSystemInDarkTheme()
    val accent = if (dark) hue.onDark else hue.onLight
    val bubble = accent.copy(alpha = if (dark) 0.22f else 0.14f).compositeOver(MaterialTheme.colorScheme.surface)
    return ChatColour(accent, if (dark) Color(0xFF121212) else Color.White, bubble)
}

/**
 * A small circle per person in [who] who has seen the chat up to this message, in their colour with the initial
 * of their [label], read out once as "Seen by …".
 */
@Composable
internal fun SeenDots(who: List<String>, thread: ChatThread, label: (String) -> String, modifier: Modifier = Modifier) {
    val labels = who.map { label(it) }
    val description = stringResource(R.string.chat_seen_by, labels.joinToString(", "))
    Row(
        modifier.clearAndSetSemantics { contentDescription = description },
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        // Sized in sp, so the circle grows with the font size and a large initial isn't cut off.
        val side = with(LocalDensity.current) { 18.sp.toDp() }
        who.forEachIndexed { i, person ->
            val colour = chatColour(person, thread)
            Box(
                Modifier.size(side).background(colour?.accent ?: MaterialTheme.colorScheme.outline, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    initial(labels[i]),
                    color = colour?.onAccent ?: MaterialTheme.colorScheme.surface,
                    style = TextStyle(fontSize = 10.sp, lineHeight = 10.sp),
                    maxLines = 1,
                )
            }
        }
    }
}

/** The first character of [name] as people see it (an emoji with a skin tone is one), upper-cased, for a seen dot. */
private fun initial(name: String): String {
    val trimmed = name.trim()
    if (trimmed.isEmpty()) return ""
    val chars = BreakIterator.getCharacterInstance()
    chars.setText(trimmed)
    return trimmed.substring(0, chars.next()).uppercase(Locale.getDefault())
}
