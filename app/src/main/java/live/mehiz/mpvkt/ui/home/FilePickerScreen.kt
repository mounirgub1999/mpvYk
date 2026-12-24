package live.mehiz.mpvkt.ui.home

import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.github.k1rakishou.fsaf.FileManager
import com.github.k1rakishou.fsaf.file.AbstractFile
import `is`.xyz.mpv.Utils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import live.mehiz.mpvkt.App
import live.mehiz.mpvkt.R
import live.mehiz.mpvkt.presentation.Screen
import live.mehiz.mpvkt.ui.player.audioExtensions
import live.mehiz.mpvkt.ui.player.imageExtensions
import live.mehiz.mpvkt.ui.player.isMatchingSubtitle
import live.mehiz.mpvkt.ui.player.isSubtitleFileName
import live.mehiz.mpvkt.ui.player.subtitleExtensions
import live.mehiz.mpvkt.ui.player.videoExtensions
import live.mehiz.mpvkt.ui.theme.spacing
import live.mehiz.mpvkt.ui.utils.FilesComparator
import live.mehiz.mpvkt.ui.utils.LocalBackStack
import java.lang.Long.signum
import java.text.StringCharacterIterator
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs

@Serializable
data class FilePickerScreen(val uri: String, val attachedSubtitleUri: String? = null) : Screen {

  @OptIn(ExperimentalMaterial3Api::class)
  @Composable
  override fun Content() {
    val backstack = LocalBackStack.current
    val fileManager = App.graph.fileManager
    val context = LocalContext.current
    val subtitlesPreferences = App.graph.subtitlesPreferences
    val directory = remember(uri) { resolveDirectory(fileManager, uri) }
    var activeSubtitleUri by rememberSaveable(uri, attachedSubtitleUri) { mutableStateOf(attachedSubtitleUri) }
    val folderTitle = remember(directory, uri) {
      directory?.let { runCatching { fileManager.getName(it) }.getOrNull() }
        ?.takeIf { it.isNotBlank() }
        ?: uri.substringAfterLast('/').ifBlank { context.getString(R.string.home_pick_file) }
    }

    Scaffold(
      topBar = {
        TopAppBar(
          title = {
            Column {
              Text(
                text = folderTitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              if (uri.startsWith("/")) {
                Text(
                  text = uri,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          },
          navigationIcon = {
            IconButton(
              onClick = {
                backstack.removeAll { it is FilePickerScreen }
              },
            ) {
              Icon(Icons.AutoMirrored.Default.ArrowBack, null)
            }
          },
        )
      },
    ) { paddingValues ->
      if (directory == null) {
        Box(
          modifier = Modifier
            .fillMaxSize()
            .padding(paddingValues)
            .padding(MaterialTheme.spacing.medium),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = stringResource(R.string.file_picker_directory_unavailable),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        return@Scaffold
      }

      FilePicker(
        directory = directory,
        onNavigate = { newFile ->
          if (fileManager.isFile(newFile)) {
            val fileName = fileManager.getName(newFile)
            if (isSubtitleFileName(fileName)) {
              activeSubtitleUri = newFile.getFullPath()
              Toast.makeText(
                context,
                context.getString(R.string.file_picker_subtitle_attached, fileName),
                Toast.LENGTH_SHORT,
              ).show()
              return@FilePicker
            }

            val videoBase = fileName.substringBeforeLast('.')
            val subtitlePaths = buildList {
              activeSubtitleUri?.let { add(it) }
              if (subtitlesPreferences.autoLoadExternal.get()) {
                val matchingSubs = runCatching { fileManager.listFiles(directory) }
                  .getOrDefault(emptyList())
                  .filter { candidate ->
                    !fileManager.isDirectory(candidate) &&
                      isMatchingSubtitle(fileName, fileManager.getName(candidate))
                  }
                  .sortedWith(
                    compareByDescending<AbstractFile> {
                      fileManager.getName(it).substringBeforeLast('.').equals(videoBase, ignoreCase = true)
                    }.thenBy { fileManager.getName(it).lowercase() },
                  )
                  .map { it.getFullPath() }
                addAll(matchingSubs)
              }
            }.distinct()

            val enabledSubUri = activeSubtitleUri?.let(HomeScreen::toPlayableUri)
            HomeScreen.playFileWithSubtitles(
              filepath = newFile.getFullPath(),
              subtitlePaths = subtitlePaths,
              context = context,
              enabledSubtitleUri = enabledSubUri,
            )
            return@FilePicker
          }

          backstack.add(
            FilePickerScreen(
              uri = newFile.getFullPath(),
              attachedSubtitleUri = activeSubtitleUri,
            ),
          )
        },
        modifier = Modifier
          .fillMaxSize()
          .padding(paddingValues),
      )
    }
  }

  private fun resolveDirectory(fileManager: FileManager, pathOrUri: String): AbstractFile? {
    val parsed = pathOrUri.toUri()
    return when {
      parsed.scheme == "content" -> runCatching { fileManager.fromUri(parsed) }.getOrNull()
      parsed.scheme == "file" -> parsed.path?.let { runCatching { fileManager.fromPath(it) }.getOrNull() }
      pathOrUri.startsWith("/") -> runCatching { fileManager.fromPath(pathOrUri) }.getOrNull()
      else -> runCatching { fileManager.fromUri(parsed) }.getOrNull()
        ?: runCatching { fileManager.fromPath(pathOrUri) }.getOrNull()
    }
  }

  @Composable
  fun FilePicker(directory: AbstractFile, onNavigate: (AbstractFile) -> Unit, modifier: Modifier = Modifier) {
    val navigator = LocalBackStack.current
    val fileManager = App.graph.fileManager
    val fileList = remember(directory) {
      runCatching {
        fileManager.listFiles(directory).filterNot { file ->
          val name = fileManager.getName(file)
          val ext = name.substringAfterLast('.', missingDelimiterValue = "").lowercase()
          val isSupportedFile = Utils.MEDIA_EXTENSIONS.contains(ext) || ext in subtitleExtensions
          name.startsWith('.') || (fileManager.isFile(file) && !isSupportedFile)
        }.sortedWith(FilesComparator(fileManager))
      }.getOrDefault(emptyList())
    }

    LazyColumn(modifier) {
      item {
        FileListing(
          file = null,
          name = "..",
          isDirectory = true,
          lastModified = null,
          length = 0L,
          onClick = { navigator.removeLastOrNull() },
          modifier = Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow),
        )
      }
      if (fileList.isEmpty()) {
        item {
          Box(
            modifier = Modifier
              .fillMaxWidth()
              .padding(MaterialTheme.spacing.large),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = stringResource(R.string.file_picker_empty),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              style = MaterialTheme.typography.bodyMedium,
            )
          }
        }
      }
      itemsIndexed(fileList, key = { _, file -> file.getFullPath() }) { index, file ->
        val isDir = remember(file) { runCatching { fileManager.isDirectory(file) }.getOrDefault(false) }
        val fileName = remember(file) { runCatching { fileManager.getName(file) }.getOrDefault("") }
        val lastModified = remember(file) { runCatching { fileManager.lastModified(file) }.getOrNull() }
        val length = remember(file, isDir) {
          if (!isDir) runCatching { fileManager.getLength(file) }.getOrNull() else null
        }
        FileListing(
          file = if (isDir) file else null,
          name = fileName,
          isDirectory = isDir,
          lastModified = lastModified,
          length = length,
          modifier = Modifier.background(
            if (index % 2 == 1) {
              MaterialTheme.colorScheme.surfaceContainerLow
            } else {
              MaterialTheme.colorScheme.surfaceContainerHigh
            },
          ),
          onClick = { onNavigate(file) },
        )
      }
    }
  }

  @Composable
  fun FileListing(
    file: AbstractFile?,
    name: String,
    isDirectory: Boolean,
    lastModified: Long?,
    length: Long?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
  ) {
    val fileManager = App.graph.fileManager
    var size: String? by remember(length) { mutableStateOf(null) }
    var time: String? by remember(lastModified) { mutableStateOf(null) }
    var items: Int? by remember(file) { mutableStateOf(null) }
    LaunchedEffect(file, isDirectory, lastModified, length) {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
        lastModified?.let {
          time = Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("dd/MM/yyyy - HH:mm:ss"))
        }
      }
      if (isDirectory && file != null) {
        items = withContext(Dispatchers.IO) {
          runCatching { fileManager.listFiles(file).size }.getOrNull()
        }
      } else if (!isDirectory) {
        length?.let { size = it.asHumanReadableByteCountBin() }
      }
    }
    Row(
      modifier = modifier
        .clickable(onClick = onClick)
        .fillMaxWidth()
        .heightIn(min = 64.dp)
        .padding(vertical = MaterialTheme.spacing.smaller, horizontal = MaterialTheme.spacing.medium),
      horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.smaller),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Icon(
        imageVector = fileIcon(
          isDirectory = isDirectory,
          fileExtension = name.substringAfterLast('.', missingDelimiterValue = "").lowercase(),
        ),
        contentDescription = null,
      )
      Column {
        Text(
          text = name,
          color = MaterialTheme.colorScheme.onSurface,
          style = MaterialTheme.typography.bodyLarge,
        )
        if (isDirectory && lastModified == null) return@Column
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = time ?: "",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
          )
          if (size != null || items != null) {
            Text(
              text = if (isDirectory) {
                pluralStringResource(
                  id = R.plurals.plural_items,
                  count = items ?: 0,
                  items ?: 0,
                )
              } else {
                size.orEmpty()
              },
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              style = MaterialTheme.typography.bodyMedium,
            )
          }
        }
      }
    }
  }

  @Composable
  fun fileIcon(isDirectory: Boolean, fileExtension: String): ImageVector {
    if (isDirectory) return Icons.Filled.Folder
    return when (fileExtension) {
      in videoExtensions -> Icons.Filled.Movie
      in audioExtensions -> Icons.Filled.Audiotrack
      in imageExtensions -> Icons.Filled.Image
      in subtitleExtensions -> Icons.Filled.Subtitles
      else -> Icons.AutoMirrored.Filled.InsertDriveFile
    }
  }

  private fun Long.asHumanReadableByteCountBin(): String {
    val absB = if (this == Long.MIN_VALUE) Long.MAX_VALUE else abs(this)
    if (absB < 1024) return "$this B"
    var value = absB
    val units = StringCharacterIterator("KMGTPE")
    var i = 40
    while (i >= 0 && absB > 0xfffccccccccccccL shr i) {
      value = value shr 10
      units.next()
      i -= 10
    }
    value *= signum(this)
    return String.format(
      locale = java.util.Locale.US,
      format = "%.1f %ciB",
      value / 1024.0,
      units.current(),
    )
  }
}
