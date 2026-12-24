package live.mehiz.mpvkt.ui.home

import android.Manifest
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.OpenableColumns
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import `is`.xyz.mpv.Utils
import `is`.xyz.mpv.Utils.PROTOCOLS
import kotlinx.serialization.Serializable
import live.mehiz.mpvkt.App
import live.mehiz.mpvkt.R
import live.mehiz.mpvkt.presentation.Screen
import live.mehiz.mpvkt.ui.player.PlayerActivity
import live.mehiz.mpvkt.ui.player.isMatchingSubtitle
import live.mehiz.mpvkt.ui.player.isSubtitleFileName
import live.mehiz.mpvkt.ui.preferences.PreferencesScreen
import live.mehiz.mpvkt.ui.theme.spacing
import live.mehiz.mpvkt.ui.utils.LocalBackStack
import java.io.File

@Serializable
object HomeScreen : Screen {
  @OptIn(ExperimentalMaterial3Api::class)
  @Composable
  override fun Content() {
    val context = LocalContext.current
    val backstack = LocalBackStack.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val fileManager = App.graph.fileManager
    val subtitlesPreferences = App.graph.subtitlesPreferences

    var hasStorageAccess by remember { mutableStateOf(hasStoragePermission(context)) }
    var pendingOpenBrowser by rememberSaveable { mutableStateOf(false) }
    var selectedSubtitleUri by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedSubtitleName by rememberSaveable { mutableStateOf<String?>(null) }

    var autoOpened by rememberSaveable { mutableStateOf(false) }

    fun openDeviceBrowser() {
      autoOpened = true
      val rootPath = Environment.getExternalStorageDirectory().absolutePath
      backstack.add(
        FilePickerScreen(
          uri = rootPath,
          attachedSubtitleUri = selectedSubtitleUri,
        ),
      )
    }

    val allFilesSettingsLauncher = rememberLauncherForActivityResult(
      ActivityResultContracts.StartActivityForResult(),
    ) {
      hasStorageAccess = hasStoragePermission(context)
      if (hasStorageAccess && pendingOpenBrowser) {
        pendingOpenBrowser = false
        openDeviceBrowser()
      }
    }

    val legacyPermissionLauncher = rememberLauncherForActivityResult(
      ActivityResultContracts.RequestPermission(),
    ) { granted ->
      hasStorageAccess = granted || hasStoragePermission(context)
      if (hasStorageAccess && pendingOpenBrowser) {
        pendingOpenBrowser = false
        openDeviceBrowser()
      }
    }

    DisposableEffect(lifecycleOwner, context) {
      val observer = LifecycleEventObserver { _, event ->
        if (event == Lifecycle.Event.ON_RESUME) {
          val granted = hasStoragePermission(context)
          hasStorageAccess = granted
          if (granted && pendingOpenBrowser) {
            pendingOpenBrowser = false
            openDeviceBrowser()
          }
        }
      }
      lifecycleOwner.lifecycle.addObserver(observer)
      onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun requestStorageAccess(openBrowserAfterGrant: Boolean) {
      pendingOpenBrowser = openBrowserAfterGrant
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val packageIntent = Intent(
          Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
          "package:${context.packageName}".toUri(),
        )
        runCatching {
          allFilesSettingsLauncher.launch(packageIntent)
        }.onFailure {
          allFilesSettingsLauncher.launch(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
        }
      } else {
        legacyPermissionLauncher.launch(Manifest.permission.READ_EXTERNAL_STORAGE)
      }
    }

    val subtitlePicker = rememberLauncherForActivityResult(
      ActivityResultContracts.OpenDocument(),
    ) { pickedUri ->
      if (pickedUri == null) return@rememberLauncherForActivityResult
      runCatching {
        context.contentResolver.takePersistableUriPermission(
          pickedUri,
          Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
      }
      val displayName = getDisplayName(context, pickedUri) ?: pickedUri.lastPathSegment.orEmpty()
      if (!isSubtitleFileName(displayName)) {
        Toast.makeText(
          context,
          context.getString(R.string.home_unsupported_subtitle),
          Toast.LENGTH_SHORT,
        ).show()
        return@rememberLauncherForActivityResult
      }
      selectedSubtitleUri = pickedUri.toString()
      selectedSubtitleName = displayName
    }

    val documentPicker = rememberLauncherForActivityResult(
      ActivityResultContracts.OpenDocument(),
    ) { pickedUri ->
      if (pickedUri == null) return@rememberLauncherForActivityResult
      runCatching {
        context.contentResolver.takePersistableUriPermission(
          pickedUri,
          Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
      }
      val subtitles = buildList {
        selectedSubtitleUri?.let { add(it) }
        if (subtitlesPreferences.autoLoadExternal.get() && hasStorageAccess) {
          addAll(findMatchingSubtitlesForUri(context, pickedUri))
        }
      }.distinct()

      val enabledSubUri = selectedSubtitleUri?.let(::toPlayableUri)
      playFileWithSubtitles(
        filepath = pickedUri.toString(),
        subtitlePaths = subtitles,
        context = context,
        enabledSubtitleUri = enabledSubUri,
      )
    }

    val directoryPicker = rememberLauncherForActivityResult(
      ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
      if (treeUri == null) return@rememberLauncherForActivityResult
      runCatching {
        context.contentResolver.takePersistableUriPermission(
          treeUri,
          Intent.FLAG_GRANT_READ_URI_PERMISSION,
        )
      }
      val directory = fileManager.fromUri(treeUri)
      if (directory == null) {
        Toast.makeText(
          context,
          context.getString(R.string.file_picker_directory_unavailable),
          Toast.LENGTH_SHORT,
        ).show()
        return@rememberLauncherForActivityResult
      }
      backstack.add(
        FilePickerScreen(
          uri = directory.getFullPath(),
          attachedSubtitleUri = selectedSubtitleUri,
        ),
      )
    }

    // Show the device files as soon as the app opens (once per launch).
    LaunchedEffect(hasStorageAccess) {
      if (hasStorageAccess && !autoOpened) openDeviceBrowser()
    }

    Scaffold(
      topBar = {
        TopAppBar(
          title = { Text(text = stringResource(id = R.string.app_name)) },
          actions = {
            IconButton(onClick = { backstack.add(PreferencesScreen) }) {
              Icon(Icons.Default.Settings, null)
            }
          },
          navigationIcon = {
            Image(
              painter = painterResource(id = R.drawable.ic_launcher_foreground),
              contentDescription = "app_logo",
            )
          },
        )
      },
    ) { padding ->
      Column(
        modifier = Modifier
          .fillMaxSize()
          .padding(padding)
          .verticalScroll(rememberScrollState())
          .padding(horizontal = MaterialTheme.spacing.medium, vertical = MaterialTheme.spacing.small),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.smaller, Alignment.CenterVertically),
      ) {
        val uri = rememberTextFieldState()
        var isUrlValid by remember { mutableStateOf(true) }
        LaunchedEffect(uri.text) {
          isUrlValid = uri.text.isEmpty() || isURLValid(uri.text.toString())
        }

        if (!hasStorageAccess) {
          Card(
            modifier = Modifier
              .fillMaxWidth()
              .widthIn(max = 420.dp)
              .padding(bottom = MaterialTheme.spacing.smaller),
            colors = CardDefaults.cardColors(
              containerColor = MaterialTheme.colorScheme.secondaryContainer,
            ),
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(MaterialTheme.spacing.medium),
              verticalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.smaller),
              horizontalAlignment = Alignment.CenterHorizontally,
            ) {
              Text(
                text = stringResource(R.string.home_storage_permission_rationale),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
              )
              Button(onClick = { requestStorageAccess(openBrowserAfterGrant = false) }) {
                Row(
                  horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.smaller),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Icon(Icons.Default.Storage, null)
                  Text(text = stringResource(R.string.home_grant_storage_permission))
                }
              }
            }
          }
        }

        OutlinedTextField(
          state = uri,
          label = { Text(stringResource(R.string.home_url_input_label)) },
          supportingText = {
            Text(if (isUrlValid) "" else stringResource(R.string.home_invalid_protocol))
          },
          trailingIcon = {
            if (!isUrlValid) Icon(Icons.Filled.Info, null)
          },
          isError = !isUrlValid,
        )

        Button(
          onClick = {
            val url = uri.text.toString()
            val subtitle = selectedSubtitleUri
            if (subtitle != null) {
              playFileWithSubtitles(
                filepath = url,
                subtitlePaths = listOf(subtitle),
                context = context,
                enabledSubtitleUri = toPlayableUri(subtitle),
              )
            } else {
              playFile(url, context)
            }
          },
          enabled = uri.text.isNotBlank() && isUrlValid,
        ) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.smaller),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Default.Link, null)
            Text(text = stringResource(R.string.home_open_url))
          }
        }

        if (selectedSubtitleName != null) {
          InputChip(
            selected = true,
            onClick = { subtitlePicker.launch(arrayOf("*/*")) },
            label = {
              Text(
                text = stringResource(R.string.home_subtitle_selected, selectedSubtitleName.orEmpty()),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            },
            leadingIcon = { Icon(Icons.Default.Subtitles, null) },
            trailingIcon = {
              IconButton(
                onClick = {
                  selectedSubtitleUri = null
                  selectedSubtitleName = null
                },
              ) {
                Icon(
                  imageVector = Icons.Default.Close,
                  contentDescription = stringResource(R.string.home_clear_subtitle),
                )
              }
            },
          )
        }

        OutlinedButton(
          onClick = { subtitlePicker.launch(arrayOf("*/*")) },
        ) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.smaller),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Default.Subtitles, null)
            Text(text = stringResource(R.string.home_pick_subtitle))
          }
        }

        Button(
          onClick = {
            if (hasStorageAccess) {
              openDeviceBrowser()
            } else {
              requestStorageAccess(openBrowserAfterGrant = true)
            }
          },
        ) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.smaller),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Default.Storage, null)
            Text(text = stringResource(R.string.home_browse_storage))
          }
        }

        OutlinedButton(
          onClick = { documentPicker.launch(arrayOf("*/*")) },
        ) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.smaller),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Default.FileOpen, null)
            Text(text = stringResource(R.string.home_pick_file))
          }
        }

        OutlinedButton(onClick = { directoryPicker.launch(null) }) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.smaller),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Default.FolderOpen, null)
            Text(text = stringResource(R.string.home_open_file_picker))
          }
        }
      }
    }
  }

  fun hasStoragePermission(context: Context): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      Environment.isExternalStorageManager()
    } else {
      ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.READ_EXTERNAL_STORAGE,
      ) == PackageManager.PERMISSION_GRANTED
    }

  fun toPlayableUri(pathOrUri: String): Uri = if (pathOrUri.startsWith("/")) {
    Uri.fromFile(File(pathOrUri))
  } else {
    pathOrUri.toUri()
  }

  // Basically a copy of:
  // https://github.com/mpv-android/mpv-android/blob/32cbff3cedea73b4616b34542cb95bf1d00504cc/app/src/main/java/is/xyz/mpv/Utils.kt#L406
  private fun isURLValid(url: String): Boolean {
    val uri = url.toUri()
    return uri.isHierarchical && !uri.isRelative &&
      !(uri.host.isNullOrBlank() && uri.path.isNullOrBlank()) &&
      PROTOCOLS.contains(uri.scheme)
  }

  private fun getDisplayName(context: Context, uri: Uri): String? {
    runCatching {
      context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
          val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
          if (index >= 0) return cursor.getString(index)
        }
      }
    }
    return uri.lastPathSegment?.substringAfterLast('/')
  }

  private fun findMatchingSubtitlesForUri(context: Context, videoUri: Uri): List<String> {
    val realPath = runCatching {
      when (videoUri.scheme) {
        "file" -> videoUri.path
        "content" -> context.contentResolver.openFileDescriptor(videoUri, "r")?.use { pfd ->
          Utils.findRealPath(pfd.fd)
        }
        else -> null
      }
    }.getOrNull() ?: return emptyList()

    val videoFile = File(realPath)
    val parentDir = videoFile.parentFile ?: return emptyList()
    val videoBase = videoFile.name.substringBeforeLast('.')
    val siblings = runCatching { parentDir.listFiles()?.toList().orEmpty() }.getOrDefault(emptyList())
    return siblings
      .filter { it.isFile && isMatchingSubtitle(videoFile.name, it.name) }
      .sortedWith(
        compareByDescending<File> { it.name.substringBeforeLast('.').equals(videoBase, ignoreCase = true) }
          .thenBy { it.name.lowercase() },
      )
      .map { it.absolutePath }
  }

  fun playFile(filepath: String, context: Context) {
    playFileWithSubtitles(filepath, emptyList(), context)
  }

  fun playFileWithSubtitles(
    filepath: String,
    subtitlePaths: List<String>,
    context: Context,
    enabledSubtitleUri: Uri? = null,
  ) {
    val mediaUri = toPlayableUri(filepath)
    val i = Intent(Intent.ACTION_VIEW, mediaUri).apply {
      setClass(context, PlayerActivity::class.java)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    val subtitleUris = subtitlePaths.map(::toPlayableUri).distinct()
    val clipData = ClipData.newRawUri("media", mediaUri)
    subtitleUris.forEach { subUri ->
      if (subUri.scheme == "content") {
        clipData.addItem(ClipData.Item(subUri))
      }
    }
    i.clipData = clipData

    if (subtitleUris.isNotEmpty()) {
      i.putExtra("subs", subtitleUris.toTypedArray())
      val toEnable = enabledSubtitleUri?.takeIf { it in subtitleUris } ?: subtitleUris.first()
      i.putExtra("subs.enable", arrayOf(toEnable))
    }
    context.startActivity(i)
  }
}
