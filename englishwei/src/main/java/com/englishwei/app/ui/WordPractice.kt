package com.englishwei.app.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.englishwei.app.data.Attempt
import com.englishwei.app.data.PendingJob
import com.englishwei.app.domain.Sentence
import com.englishwei.app.domain.Token
import com.englishwei.app.domain.practiceWords
import com.englishwei.app.domain.wordTarget

// Real word offsets are non-negative. An unselected passage picker includes every sentence.
internal const val ALL_PASSAGE_WORDS = -1

/** A tap selects a word. The separate picker gives each word a larger touch target. */
@Composable
internal fun PracticeEnglish(line: Sentence, enabled: Boolean, select: (Int, Boolean) -> Unit,
                             size: Int = 19, marked: Token? = null) {
    val words = remember(line.en, line.start) { line.practiceWords() }
    val text = remember(line.en, line.start, marked) {
        buildAnnotatedString {
            append(line.en)
            if (marked != null && marked in words) {
                addStyle(SpanStyle(color = Pine, background = Lime), marked.start - line.start, marked.end - line.start)
            }
        }
    }
    ClickableText(
        text = text,
        style = LocalTextStyle.current.copy(color = Charcoal, fontSize = size.sp, lineHeight = (size + 8).sp)
    ) { cursor ->
        if (enabled) {
            // ClickableText returns a caret position, including the right edge of the last letter.
            words.firstOrNull { line.start + cursor in it.start..it.end }?.let { select(it.start, true) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun WordPracticeDialog(scene: String, line: Sentence, selected: Int?,
                                all: List<Attempt>, jobs: List<PendingJob>, vm: PracticeViewModel,
                                audio: PracticeAudio, choose: (Int) -> Unit, dismiss: () -> Unit) {
    val words = remember(line.en, line.start) { line.practiceWords() }
    val word = words.firstOrNull { it.start == selected }
    val free = audio.recording == null && !vm.busy
    val scroll = rememberScrollState()
    LaunchedEffect(selected) { scroll.scrollTo(0) }
    Dialog(onDismissRequest = { if (free) dismiss() },
        properties = DialogProperties(dismissOnBackPress = free, dismissOnClickOutside = free,
            usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(12.dp).widthIn(max = 520.dp).fillMaxWidth(), shape = Rounded, color = Paper) {
            Column {
                Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(if (word == null) "选词练习" else "单词跟读", Modifier.weight(1f),
                        fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    TextButton(dismiss, enabled = free) { Text("返回原句") }
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(scroll).padding(bottom = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (word != null) {
                        Text(word.text, Modifier.padding(horizontal = 16.dp), color = Pine,
                            fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.Bold)
                        Box(Modifier.padding(horizontal = 16.dp)) {
                            PracticeEnglish(line, free, { offset, _ -> choose(offset) }, size = 16, marked = word)
                        }
                        SpeechPanel(word.wordTarget(scene), all, jobs, vm, audio)
                        vm.problem?.let { Text(it, Modifier.padding(horizontal = 16.dp),
                            color = MaterialTheme.colorScheme.error) }
                    }
                    Column(Modifier.padding(horizontal = 16.dp)) {
                        Text(if (word == null) "点一个词开始练习" else "本句换词", color = Pine,
                            fontWeight = FontWeight.Bold)
                        Text("单独练习不影响原句评分和训练进度。", color = Muted,
                            style = MaterialTheme.typography.bodySmall)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            words.forEach { token ->
                                FilterChip(selected = token == word, enabled = free,
                                    onClick = { choose(token.start) }, label = { Text(token.text) })
                            }
                        }
                        VoiceHelp(audio)
                    }
                }
            }
        }
    }
}
