package com.tvbox.kotlin.feature.detail.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.tvbox.kotlin.core.common.bean.Movie
import com.tvbox.kotlin.core.design.focus.polarisFocus
import com.tvbox.kotlin.core.ui.R as uiR
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisComposeDialog
import com.tvbox.kotlin.core.ui.dialog.compose.PolarisDialogCard
import com.tvbox.kotlin.core.ui.dialog.compose.polarisVs

/**
 * 详情页快速搜索对话框（Compose 版）：
 * 顶部为分词词条（横向列表），下方为各源搜索结果列表（纵向列表），
 * 点击分词换词重搜，点击结果跳转对应源详情。尺寸同 dialog_quick_search。
 */
class QuickSearchDialog(context: Context) : PolarisComposeDialog(context) {

    private val words = mutableStateListOf<String>()
    private val results = mutableStateListOf<Movie.Video>()

    var onWordClick: ((String) -> Unit)? = null
    var onResultClick: ((Movie.Video) -> Unit)? = null
    var sourceNameResolver: ((String?) -> String?)? = null

    init {
        setDialogContent { close ->
            PolarisDialogCard(maxWidth = polarisVs(720), contentPadding = polarisVs(20)) {
                Column(Modifier.fillMaxWidth().height(polarisVs(600))) {
                    Text(
                        text = stringResource(uiR.string.quick_search_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(polarisVs(10)))
                    LazyRow(
                        modifier = Modifier.fillMaxWidth().height(polarisVs(50)),
                        horizontalArrangement = Arrangement.spacedBy(polarisVs(5)),
                    ) {
                        items(words) { word ->
                            WordChip(word) { onWordClick?.invoke(word) }
                        }
                    }
                    Spacer(Modifier.height(polarisVs(10)))
                    LazyColumn(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(polarisVs(5)),
                    ) {
                        items(results) { video ->
                            val sourceName = sourceNameResolver?.invoke(video.sourceKey)
                                ?: video.sourceKey ?: ""
                            ResultRow(
                                sourceName = sourceName,
                                content = "${video.name ?: ""} ${video.type ?: ""} ${video.note ?: ""}".trim(),
                            ) {
                                onResultClick?.invoke(video)
                                close()
                            }
                        }
                    }
                }
            }
        }
    }

    fun setWords(words: List<String>) {
        this.words.clear()
        this.words.addAll(words)
    }

    fun setResults(results: List<Movie.Video>) {
        this.results.clear()
        this.results.addAll(results)
    }

    fun addResults(results: List<Movie.Video>) {
        this.results.addAll(results)
    }

    @androidx.compose.runtime.Composable
    private fun WordChip(text: String, onClick: () -> Unit) {
        val shape = RoundedCornerShape(10.dp)
        Box(
            modifier = Modifier
                .height(polarisVs(50))
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f), shape)
                .polarisFocus(shape = shape, scale = 1.03f, onClick = onClick)
                .padding(horizontal = polarisVs(12)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    @androidx.compose.runtime.Composable
    private fun ResultRow(sourceName: String, content: String, onClick: () -> Unit) {
        val shape = RoundedCornerShape(10.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = polarisVs(50))
                .clip(shape)
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f), shape)
                .polarisFocus(shape = shape, scale = 1.01f, onClick = onClick)
                .padding(horizontal = polarisVs(10), vertical = polarisVs(10)),
            contentAlignment = Alignment.CenterStart,
        ) {
            val text = if (sourceName.isEmpty()) {
                buildAnnotatedString { append(content) }
            } else {
                buildAnnotatedString {
                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.onSurfaceVariant)) {
                        append(sourceName)
                    }
                    append("  ")
                    append(content)
                }
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
