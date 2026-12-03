package com.h3.studio

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

class ResultsProjectSession(initialProject: String) {
    var project by mutableStateOf(initialProject)
        internal set

    internal var refreshVersion by mutableIntStateOf(0)
        private set

    fun refresh() {
        refreshVersion++
    }
}

val LocalResultsProjects = staticCompositionLocalOf<ResultsProjectSession> { error("Results project session is missing") }

@Composable
fun ResultsProjectEntry() {
    val session = LocalResultsProjects.current
    rememberResultsProjects(session)
    val project = session.project
    if (project.isBlank()) {
        ArrowPreference(title = "选择项目", onClick = { Ui.open("result-projects") })
        return
    }
    BasicComponent(
        onClick = { Ui.open("browse-clips") },
        endActions = {
            TextButton(text = "切换", onClick = {
                Ui.open("browse-clips")
                Ui.open("result-projects")
            })
        },
    ) {
        Text("项目片段", style = MiuixTheme.textStyles.headline1)
        Text(
            project, style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun ResultsProjectPicker() {
    val session = LocalResultsProjects.current
    val connected = Store.connected
    val projects = rememberResultsProjects(session)
    NamePicker(
        choices = projects?.getOrNull().orEmpty(),
        selected = session.project,
        searchLabel = "搜索项目名称",
        emptyText = if (connected) "暂无项目" else "等待连接电脑",
        onChoose = { project ->
            session.project = project
            // The only nested entrance to this picker is from browse-clips.
            if (Ui.depth > 1) Ui.open("browse-clips") else Ui.replace("browse-clips")
        },
        modifier = Modifier.fillMaxSize(),
        loading = connected && projects == null,
        error = projects?.exceptionOrNull()?.let { it.message ?: "读取项目失败" },
        onRetry = session::refresh,
        itemActions = { choice ->
            DeleteAction(name = choice.name, summary = VideoProjectDeleteSummary, onDeleted = {
                if (session.project == choice.name) {
                    session.project = projects?.getOrNull()?.firstOrNull { it.name != choice.name }?.name.orEmpty()
                }
            }) { Store.deleteVideoProject(choice.name) }
        },
    )
}

@Composable
fun ResultsProjectClips() {
    val session = LocalResultsProjects.current
    val navigator = LocalNavigator.current
    val projects = rememberResultsProjects(session)
    val project = session.project
    if (project.isBlank()) {
        ArrowPreference(title = "选择项目", onClick = { Ui.replace("result-projects") })
        return
    }
    val connected = Store.connected
    val projectExists = projects?.getOrNull()?.any { it.name == project } == true
    val response = rememberResultsRead(session, connected && projectExists, project) {
        val clips = Store.api.get(
            "/amiaomiao_h3/clip_bin/list", "project" to project, "asset_kind" to "stage_dual", "strict" to 1,
        ).getJSONArray("clips")
        List(clips.length(), clips::getJSONObject)
    }
    val clips = response?.getOrNull().orEmpty()
    val failure = projects?.exceptionOrNull() ?: response?.exceptionOrNull()
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                project, modifier = Modifier.weight(1f), style = MiuixTheme.textStyles.title4,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            TextButton(text = "切换", onClick = { Ui.open("result-projects") })
        }
        key(session, project) {
            var query by rememberSaveable { mutableStateOf("") }
            val term = query.trim()
            val matches = remember(clips, term) {
                if (term.isEmpty()) clips else clips.filter { clipName(it).contains(term, ignoreCase = true) }
            }
            val list = rememberLazyListState()
            PickerSearchField(
                query = query,
                onQueryChange = {
                    query = it
                    list.requestScrollToItem(0)
                },
                label = "搜索片段名称",
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            )
            val status = when {
                !connected -> "等待连接电脑"
                failure != null -> null
                response == null -> "正在读取…"
                term.isEmpty() -> "${clips.size} 个片段"
                else -> "匹配 ${matches.size} / ${clips.size} 个片段"
            }
            if (status != null) Text(
                status, modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(), state = list,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 12.dp),
            ) {
                if (failure != null) item {
                    ArrowPreference(
                        title = "读取失败，点按重试",
                        summary = failure.message ?: "读取片段失败",
                        onClick = session::refresh,
                    )
                }
                items(matches, key = { it.getString("clip_id") }) { clip ->
                    val hasVideo = clip.optBoolean("has_video")
                    val canRefine = clip.optString("stage_revision").isNotEmpty() &&
                        clip.optJSONObject("variants")?.optJSONObject("一采")?.optBoolean("has_latent") == true
                    ProjectClipRow(clip, onClick = {
                        if (hasVideo) navigator.media(Store.clipOutput(clip))
                    }) {
                        if (hasVideo) TextButton(text = "保存", onClick = { Store.save(Store.clipOutput(clip)) })
                        if (clip.optString("clip_stage") == "dual") {
                            TextButton(text = "接续", onClick = { Store.useClip(clip, false) })
                        }
                        if (canRefine) TextButton(text = "提升画质", onClick = { Store.useClip(clip, true) })
                        DeleteAction(
                            name = clipName(clip),
                            summary = "将删除电脑上的整个片段，包括一采、二采视频及 latent 缓存，删除后不可恢复。",
                        ) { Store.deleteProjectClip(project, clip) }
                    }
                }
            }
        }
    }
}

@Composable
fun ProjectClipRow(
    clip: JSONObject,
    onClick: () -> Unit,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            AsyncImage(
                model = clip.optString("thumbnail_url").takeIf(String::isNotEmpty)?.let(Store.api::absolute),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.height(64.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)),
            )
            Column(Modifier.weight(1f)) {
                Text(clipName(clip), style = MiuixTheme.textStyles.title4, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val stage = if (clip.optString("clip_stage") == "draft") "预览草稿" else "成片"
                Text(
                    "$stage · ${clip.optString("created_at")}",
                    style = MiuixTheme.textStyles.footnote1, color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) { actions() }
    }
}

@Composable
private fun rememberResultsProjects(session: ResultsProjectSession): Result<List<NamedChoice>>? =
    rememberResultsRead(session, Store.connected) {
        val projects = Store.api.get("/amiaomiao_h3/clip_bin/projects", "asset_kind" to "stage_dual").videoProjectChoices()
        if (session.project.isNotBlank() && projects.none { it.name == session.project }) {
            session.project = projects.firstOrNull()?.name.orEmpty()
        }
        projects
    }

@Composable
private fun <T> rememberResultsRead(
    session: ResultsProjectSession,
    connected: Boolean,
    project: String? = null,
    read: suspend () -> T,
): Result<T>? {
    val request = remember(session, Store.server, Store.projectVersion, connected, project, session.refreshVersion) {
        mutableStateOf<Result<T>?>(null)
    }
    LaunchedEffect(request) {
        if (!connected) return@LaunchedEffect
        request.value = try {
            Result.success(read())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Result.failure(failure)
        }
    }
    return request.value
}
