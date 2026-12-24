package live.mehiz.mpvkt.ui.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.FileOpen
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ListItem
import androidx.compose.material3.TextButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import `is`.xyz.mpv.Utils.PROTOCOLS
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import live.mehiz.mpvkt.R
import live.mehiz.mpvkt.presentation.Screen
import live.mehiz.mpvkt.ui.player.PlayerActivity
import live.mehiz.mpvkt.ui.preferences.PreferencesScreen
import live.mehiz.mpvkt.ui.theme.spacing

object HomeScreen : Screen() {
  @OptIn(ExperimentalMaterial3Api::class)
  @Composable
  override fun Content() {
    val context = LocalContext.current
    val navigator = LocalNavigator.currentOrThrow
    val scope = rememberCoroutineScope()
    val repository = remember { FileRepository(context) }
    val prefs = remember { context.getSharedPreferences("home_files", Context.MODE_PRIVATE) }
    var root by rememberSaveable { mutableStateOf(prefs.getString("root", "") ?: "") }
    var path by rememberSaveable { mutableStateOf(listOf<String>()) }
    var files by remember { mutableStateOf(listOf<FileRepository.FileItem>()) }
    var version by remember { mutableIntStateOf(0) }
    var toDelete by remember { mutableStateOf<FileRepository.FileItem?>(null) }
    var toRename by remember { mutableStateOf<FileRepository.FileItem?>(null) }
    var creating by remember { mutableStateOf(false) }
    var newName by remember { mutableStateOf("") }

    fun currentFolder(tree: Uri) = path.lastOrNull() ?: repository.rootId(tree)

    fun runAction(action: () -> Boolean) {
      scope.launch {
        val ok = withContext(Dispatchers.IO) { action() }
        if (!ok) Toast.makeText(context, "تعذّرت العملية", Toast.LENGTH_SHORT).show()
        version++
      }
    }

    LaunchedEffect(root, path, version) {
      files = if (root.isEmpty()) {
        emptyList()
      } else {
        withContext(Dispatchers.IO) {
          runCatching {
            val tree = Uri.parse(root)
            repository.list(tree, currentFolder(tree))
          }.getOrDefault(emptyList())
        }
      }
    }

    BackHandler(enabled = path.isNotEmpty()) { path = path.dropLast(1) }

    Scaffold(
      topBar = {
        TopAppBar(
          title = { Text(text = stringResource(id = R.string.app_name)) },
          actions = {
            IconButton(onClick = { navigator.push(PreferencesScreen) }) {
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
          .padding(padding),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
      ) {
        var uri by remember { mutableStateOf("") }
        var isUrlValid by remember { mutableStateOf(true) }
        OutlinedTextField(
          value = uri,
          label = { Text(stringResource(R.string.home_url_input_label)) },
          onValueChange = {
            uri = it
            isUrlValid = it.isBlank() || isURLValid(it)
          },
          supportingText = {
            Text(if (isUrlValid) "" else stringResource(R.string.home_invalid_protocol))
          },
          trailingIcon = {
            if (!isUrlValid) Icon(Icons.Filled.Info, null)
          },
          isError = !isUrlValid,
          maxLines = 5,
        )
        Button(
          onClick = { playFile(uri, context) },
          enabled = uri.isNotBlank() && isUrlValid,
        ) {
          Row(
            horizontalArrangement = Arrangement.spacedBy(MaterialTheme.spacing.smaller),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Default.Link, null)
            Text(text = stringResource(R.string.home_open_url))
          }
        }
        val documentPicker = rememberLauncherForActivityResult(
          ActivityResultContracts.OpenDocument(),
        ) {
          if (it == null) return@rememberLauncherForActivityResult
          playFile(it.toString(), context)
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
        val directoryPicker = rememberLauncherForActivityResult(
          ActivityResultContracts.OpenDocumentTree(),
        ) {
          if (it == null) return@rememberLauncherForActivityResult
          context.contentResolver.takePersistableUriPermission(
            it,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
          )
          prefs.edit().putString("root", it.toString()).apply()
          path = emptyList()
          root = it.toString()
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

        if (root.isNotEmpty()) {
          Row {
            IconButton(onClick = { path = path.dropLast(1) }, enabled = path.isNotEmpty()) {
              Icon(Icons.Default.ArrowUpward, "رجوع")
            }
            IconButton(onClick = { newName = ""; creating = true }) {
              Icon(Icons.Default.CreateNewFolder, "مجلد جديد")
            }
          }
          LazyColumn(modifier = Modifier.weight(1f)) {
            items(files, key = { it.documentId }) { item ->
              ListItem(
                modifier = Modifier.clickable {
                  if (item.isDirectory) {
                    path = path + item.documentId
                  } else {
                    playFile(item.uri.toString(), context)
                  }
                },
                leadingContent = {
                  Icon(if (item.isDirectory) Icons.Default.Folder else Icons.Default.Movie, null)
                },
                headlineContent = { Text(item.name) },
                trailingContent = {
                  Row {
                    IconButton(onClick = { newName = item.name; toRename = item }) {
                      Icon(Icons.Default.Edit, "إعادة تسمية")
                    }
                    IconButton(onClick = { toDelete = item }) {
                      Icon(Icons.Default.Delete, "حذف")
                    }
                  }
                },
              )
            }
          }
        }
      }
    }

    toDelete?.let { item ->
      AlertDialog(
        onDismissRequest = { toDelete = null },
        title = { Text("حذف نهائي؟") },
        text = { Text(item.name) },
        confirmButton = {
          TextButton(onClick = { toDelete = null; runAction { repository.delete(item) } }) {
            Text("حذف")
          }
        },
        dismissButton = { TextButton(onClick = { toDelete = null }) { Text("إلغاء") } },
      )
    }

    if (creating || toRename != null) {
      val close = { creating = false; toRename = null }
      AlertDialog(
        onDismissRequest = close,
        title = { Text(if (creating) "مجلد جديد" else "إعادة تسمية") },
        text = { OutlinedTextField(value = newName, onValueChange = { newName = it }, singleLine = true) },
        confirmButton = {
          TextButton(
            enabled = newName.isNotBlank(),
            onClick = {
              val target = toRename
              val name = newName.trim()
              val tree = Uri.parse(root)
              close()
              runAction {
                if (target == null) {
                  repository.createFolder(tree, currentFolder(tree), name)
                } else {
                  repository.rename(target, name)
                }
              }
            },
          ) { Text("موافق") }
        },
        dismissButton = { TextButton(onClick = close) { Text("إلغاء") } },
      )
    }
  }

  // Basically a copy of:
  // https://github.com/mpv-android/mpv-android/blob/32cbff3cedea73b4616b34542cb95bf1d00504cc/app/src/main/java/is/xyz/mpv/Utils.kt#L406
  private fun isURLValid(url: String): Boolean {
    val uri = Uri.parse(url)
    return uri.isHierarchical && !uri.isRelative &&
      !(uri.host.isNullOrBlank() && uri.path.isNullOrBlank()) &&
      PROTOCOLS.contains(uri.scheme)
  }

  fun playFile(
    filepath: String,
    context: Context,
  ) {
    val i = Intent(Intent.ACTION_VIEW, Uri.parse(filepath))
    i.setClass(context, PlayerActivity::class.java)
    context.startActivity(i)
  }
}
