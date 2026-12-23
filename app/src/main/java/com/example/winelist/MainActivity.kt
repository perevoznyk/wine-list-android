package com.example.winelist

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private val Red = Color(0xFFB71C1C)
private val WineTypes = listOf("Red Wine", "White Wine", "Rosé", "Sparkling", "Dessert", "Fortified")

private val WineCountries = listOf(
    "Argentina", "Australia", "Austria", "Brazil", "Bulgaria", "Canada", "Chile", "Croatia",
    "France", "Georgia", "Germany", "Greece", "Hungary", "Israel", "Italy", "Lebanon",
    "Mexico", "Moldova", "Morocco", "New Zealand", "Portugal", "Romania", "Slovenia",
    "South Africa", "Spain", "Switzerland", "Uruguay", "USA"
)

private val Shops = listOf(
    "Aldi", "Albert Heijn", "Bio-Planet", "Carrefour", "Colruyt", "Delhaize",
    "Jumbo", "Lidl", "Match", "OKay", "Spar"
)

enum class SortMode(val label: String) {
    NAME("Name A–Z"), RATING("Rating (best first)"), NEWEST("Newest first")
}

class MainActivity : ComponentActivity() {
    private var sharedUri by mutableStateOf<Uri?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val db = WineDb(this)
        // only on a fresh start, so a screen rotation doesn't add the photo twice
        if (savedInstanceState == null) handleShareIntent(intent)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(primary = Red, onPrimary = Color.White)) {
                App(db, sharedUri) { sharedUri = null }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShareIntent(intent)
    }

    private fun handleShareIntent(i: Intent?) {
        if (i?.action == Intent.ACTION_SEND && i.type?.startsWith("image/") == true) {
            val uri = if (Build.VERSION.SDK_INT >= 33) {
                i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION") i.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)
            }
            if (uri != null) sharedUri = uri
        }
    }
}

private fun dupKey(w: Wine) =
    w.name.trim().lowercase() + "|" + w.type.trim().lowercase() + "|" + w.country.trim().lowercase()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun App(db: WineDb, sharedUri: Uri?, onSharedHandled: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    val prefs = remember { ctx.getSharedPreferences("settings", Context.MODE_PRIVATE) }
    var wines by remember { mutableStateOf(db.all()) }
    var editing by remember { mutableStateOf<Wine?>(null) }
    var query by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var sort by remember {
        mutableStateOf(
            runCatching { SortMode.valueOf(prefs.getString("sort", null) ?: "NAME") }.getOrDefault(SortMode.NAME)
        )
    }
    var typeFilter by remember { mutableStateOf<String?>(null) }
    var sortMenu by remember { mutableStateOf(false) }
    var filterMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    var toDelete by remember { mutableStateOf<Wine?>(null) }
    var restoreUri by remember { mutableStateOf<Uri?>(null) }

    fun refresh() { wines = db.all() }
    fun toast(msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
    fun deleteWine(w: Wine) {
        db.delete(w.id)
        w.photo?.let { File(it).delete() }
        refresh()
    }

    // a photo shared from another app: save it and open a new record with it
    LaunchedEffect(sharedUri) {
        if (sharedUri != null) {
            val path = withContext(Dispatchers.IO) { Images.saveFromUri(ctx, sharedUri) }
            onSharedHandled()
            if (path != null) {
                searching = false; query = ""
                editing = Wine(name = "", rating = 0, type = "Red Wine", photo = path)
            } else toast("Could not read the shared image")
        }
    }

    val visible = remember(wines, query, sort, typeFilter) {
        wines
            .filter { typeFilter == null || it.type == typeFilter }
            .filter {
                it.name.contains(query, true) || it.type.contains(query, true) ||
                    it.country.contains(query, true) || it.shop.contains(query, true)
            }
            .let {
                when (sort) {
                    SortMode.NAME -> it.sortedBy { w -> w.name.lowercase() }
                    SortMode.RATING -> it.sortedByDescending { w -> w.rating }
                    SortMode.NEWEST -> it.sortedByDescending { w -> w.id }
                }
            }
    }

    // ---- file launchers -------------------------------------------------
    val pdfSave = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        if (uri != null) {
            val list = visible
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { PdfExporter.write(list, it) } }.isSuccess
                }
                toast(if (ok) "PDF saved" else "Could not save PDF")
            }
        }
    }
    val csvSave = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) {
            val list = wines
            scope.launch {
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        ctx.contentResolver.openOutputStream(uri)!!.use { it.write(Csv.write(list).toByteArray(Charsets.UTF_8)) }
                    }.isSuccess
                }
                toast(if (ok) "CSV saved (${list.size} records)" else "Could not save CSV")
            }
        }
    }
    val csvOpen = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val added = withContext(Dispatchers.IO) {
                    runCatching {
                        val text = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes().toString(Charsets.UTF_8) }
                        val existing = db.all().map(::dupKey).toMutableSet()
                        var n = 0
                        for (w in Csv.parse(text)) if (existing.add(dupKey(w))) { db.insert(w); n++ }
                        n
                    }.getOrNull()
                }
                if (added == null) toast("Could not read CSV") else { refresh(); toast("Imported $added new records") }
            }
        }
    }
    val zipSave = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            val list = wines
            scope.launch {
                val n = withContext(Dispatchers.IO) {
                    runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { PhotoZip.write(list, it) } }.getOrNull()
                }
                toast(
                    when {
                        n == null -> "Could not save ZIP"
                        n == 0 -> "No photos to export"
                        else -> "Exported $n photos"
                    }
                )
            }
        }
    }

    val backupSave = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) {
            val list = wines
            scope.launch {
                val n = withContext(Dispatchers.IO) {
                    runCatching { ctx.contentResolver.openOutputStream(uri)!!.use { Backup.write(list, it) } }.getOrNull()
                }
                toast(if (n == null) "Backup failed" else "Backup saved: ${list.size} wines, $n photos")
            }
        }
    }
    val restoreOpen = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) restoreUri = uri
    }

    // ---- editor screen --------------------------------------------------
    val current = editing
    if (current != null) {
        fun closeEditor() {
            // a cancelled new record: remove its photo file
            if (current.id == 0L) current.photo?.let { File(it).delete() }
            editing = null
        }
        BackHandler { closeEditor() }
        EditorScreen(
            orig = current,
            onSave = { w ->
                if (w.id == 0L) db.insert(w) else db.update(w)
                if (w.photo != current.photo) current.photo?.let { File(it).delete() }
                refresh(); editing = null
            },
            onDelete = { deleteWine(current); editing = null },
            onClose = { closeEditor() }
        )
        return
    }

    // ---- list screen ----------------------------------------------------
    BackHandler(enabled = searching) { searching = false; query = "" }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    if (searching) {
                        TextField(
                            value = query, onValueChange = { query = it },
                            placeholder = { Text("Search", color = Color(0xCCFFFFFF)) },
                            singleLine = true,
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = Color.Transparent,
                                unfocusedContainerColor = Color.Transparent,
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent,
                                focusedTextColor = Color.White, unfocusedTextColor = Color.White,
                                cursorColor = Color.White
                            )
                        )
                    } else Text("Wines (${visible.size})")
                },
                navigationIcon = {
                    if (searching) IconButton(onClick = { searching = false; query = "" }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Close search")
                    }
                },
                actions = {
                    if (!searching) IconButton(onClick = { searching = true }) { Icon(Icons.Default.Search, "Search") }
                    Box {
                        IconButton(onClick = { sortMenu = true }) { Icon(Icons.AutoMirrored.Filled.Sort, "Sort") }
                        DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                            SortMode.values().forEach { m ->
                                DropdownMenuItem(text = { Text(m.label) }, onClick = {
                                    sort = m
                                    prefs.edit().putString("sort", m.name).apply()
                                    sortMenu = false
                                })
                            }
                        }
                    }
                    Box {
                        IconButton(onClick = { filterMenu = true }) { Icon(Icons.Default.FilterList, "Filter") }
                        DropdownMenu(expanded = filterMenu, onDismissRequest = { filterMenu = false }) {
                            DropdownMenuItem(text = { Text("All types") }, onClick = { typeFilter = null; filterMenu = false })
                            wines.map { it.type }.filter { it.isNotBlank() }.distinct().sorted().forEach { t ->
                                DropdownMenuItem(text = { Text(t) }, onClick = { typeFilter = t; filterMenu = false })
                            }
                        }
                    }
                    Box {
                        IconButton(onClick = { moreMenu = true }) { Icon(Icons.Default.MoreVert, "More") }
                        DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                            DropdownMenuItem(text = { Text("Print") }, onClick = {
                                moreMenu = false
                                val list = visible
                                scope.launch {
                                    val f = File(ctx.cacheDir, "print.pdf")
                                    withContext(Dispatchers.IO) { FileOutputStream(f).use { PdfExporter.write(list, it) } }
                                    PdfExporter.print(ctx, f)
                                }
                            })
                            DropdownMenuItem(text = { Text("Save as PDF") }, onClick = { moreMenu = false; pdfSave.launch("wine-list.pdf") })
                            DropdownMenuItem(text = { Text("Export CSV") }, onClick = { moreMenu = false; csvSave.launch("wine-list.csv") })
                            DropdownMenuItem(text = { Text("Import CSV") }, onClick = { moreMenu = false; csvOpen.launch(arrayOf("*/*")) })
                            DropdownMenuItem(text = { Text("Export photos (ZIP)") }, onClick = { moreMenu = false; zipSave.launch("wine-photos.zip") })
                            DropdownMenuItem(text = { Text("Backup (ZIP with photos)") }, onClick = {
                                moreMenu = false
                                backupSave.launch("wine-backup-${java.time.LocalDate.now()}.zip")
                            })
                            DropdownMenuItem(text = { Text("Restore from backup") }, onClick = { moreMenu = false; restoreOpen.launch(arrayOf("*/*")) })
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Red, titleContentColor = Color.White,
                    actionIconContentColor = Color.White, navigationIconContentColor = Color.White
                )
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { editing = Wine(name = "", rating = 0, type = "Red Wine", photo = null) },
                containerColor = Red, contentColor = Color.White
            ) { Icon(Icons.Default.Add, "Add wine") }
        }
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize()) {
            if (visible.isEmpty()) {
                Text("No wines yet – tap + to add one", Modifier.align(Alignment.Center), color = Color.Gray)
            }
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(visible, key = { it.id }) { w ->
                    WineRow(w, onClick = { editing = w }, onLongClick = { toDelete = w })
                }
            }
        }
    }

    restoreUri?.let { uri ->
        AlertDialog(
            onDismissRequest = { restoreUri = null },
            title = { Text("Restore backup?") },
            text = { Text("All current wines and photos will be replaced by the contents of the backup.") },
            confirmButton = {
                TextButton(onClick = {
                    restoreUri = null
                    scope.launch {
                        val n = withContext(Dispatchers.IO) {
                            runCatching {
                                val restored = ctx.contentResolver.openInputStream(uri)!!.use { Backup.read(ctx, it) }
                                val old = db.all()
                                db.replaceAll(restored)
                                old.forEach { w -> w.photo?.let { p -> File(p).delete() } }
                                restored.size
                            }.getOrNull()
                        }
                        if (n == null) toast("Could not restore: not a valid backup file")
                        else { refresh(); toast("Restored $n wines") }
                    }
                }) { Text("Restore", color = Red) }
            },
            dismissButton = { TextButton(onClick = { restoreUri = null }) { Text("Cancel") } }
        )
    }

    toDelete?.let { w ->
        AlertDialog(
            onDismissRequest = { toDelete = null },
            title = { Text("Delete wine?") },
            text = { Text(w.name) },
            confirmButton = { TextButton(onClick = { deleteWine(w); toDelete = null }) { Text("Delete", color = Red) } },
            dismissButton = { TextButton(onClick = { toDelete = null }) { Text("Cancel") } }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun WineRow(w: Wine, onClick: () -> Unit, onLongClick: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = onLongClick),
        colors = CardDefaults.cardColors(containerColor = Color.White),
        elevation = CardDefaults.cardElevation(2.dp)
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Thumb(w.photo, 88.dp)
            Spacer(Modifier.width(16.dp))
            Column {
                Text(w.name, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                Stars(w.rating)
                Spacer(Modifier.height(4.dp))
                Text(
                    listOf(w.type, w.country).filter { it.isNotBlank() }.joinToString(" · "),
                    fontSize = 18.sp, fontStyle = FontStyle.Italic
                )
                if (w.shop.isNotBlank()) Text(w.shop, fontSize = 16.sp, color = Color.Gray)
            }
        }
    }
}

@Composable
fun Thumb(path: String?, size: Dp) {
    val px = with(LocalDensity.current) { size.roundToPx() }
    val bmp by produceState<ImageBitmap?>(null, path, px) {
        value = path?.let { withContext(Dispatchers.IO) { Images.thumb(it, px)?.asImageBitmap() } }
    }
    Box(
        Modifier.size(size).clip(CircleShape).background(Color(0xFFEEEEEE)),
        contentAlignment = Alignment.Center
    ) {
        val b = bmp
        if (b != null) Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Text("🍷", fontSize = (size.value / 2.5f).sp)
    }
}

@Composable
fun PhotoView(path: String?, modifier: Modifier) {
    val bmp by produceState<ImageBitmap?>(null, path) {
        value = path?.let { withContext(Dispatchers.IO) { Images.load(it, 1400)?.asImageBitmap() } }
    }
    Box(
        modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xFFEEEEEE)),
        contentAlignment = Alignment.Center
    ) {
        val b = bmp
        if (b != null) Image(b, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        else Text("🍷", fontSize = 64.sp)
    }
}

/** Free text field with a dropdown of suggestions (countries, shops...). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SuggestField(label: String, value: String, options: List<String>, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    // when the text already is a full option, show the whole list again
    val items = if (options.any { it.equals(value.trim(), true) }) options
                else options.filter { it.contains(value.trim(), true) }
    ExposedDropdownMenuBox(expanded = open, onExpandedChange = { open = it }) {
        OutlinedTextField(
            value = value,
            onValueChange = { onChange(it); open = true },
            label = { Text(label) },
            singleLine = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = open) },
            modifier = Modifier.menuAnchor().fillMaxWidth()
        )
        ExposedDropdownMenu(expanded = open && items.isNotEmpty(), onDismissRequest = { open = false }) {
            items.forEach { c ->
                DropdownMenuItem(text = { Text(c) }, onClick = { onChange(c); open = false })
            }
        }
    }
}

@Composable
fun Stars(rating: Int, size: Dp = 28.dp, onSet: ((Int) -> Unit)? = null) {
    Row {
        for (i in 1..5) {
            var m = Modifier.size(size)
            if (onSet != null) m = m.clickable { onSet(i) }
            Icon(Icons.Default.Star, null, modifier = m, tint = if (i <= rating) Red else Color(0xFFDDDDDD))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditorScreen(orig: Wine, onSave: (Wine) -> Unit, onDelete: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(orig.name) }
    var type by remember { mutableStateOf(orig.type) }
    var country by remember { mutableStateOf(orig.country) }
    var shop by remember { mutableStateOf(orig.shop) }
    var rating by remember { mutableStateOf(orig.rating) }
    var photo by remember { mutableStateOf(orig.photo) }
    var confirmDelete by remember { mutableStateOf(false) }

    fun takePhoto(uri: Uri) = scope.launch {
        val p = withContext(Dispatchers.IO) { Images.saveFromUri(ctx, uri) }
        if (p != null) {
            // discard an unsaved photo chosen earlier in this editing session
            if (photo != null && photo != orig.photo) File(photo!!).delete()
            photo = p
        }
    }

    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) takePhoto(uri)
    }
    val camFile = remember { File(ctx.cacheDir, "camera.jpg") }
    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        if (ok) takePhoto(Uri.fromFile(camFile))
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (orig.id == 0L) "Add wine" else "Edit wine") },
                navigationIcon = { IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    if (orig.id != 0L) IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Default.Delete, "Delete") }
                    IconButton(onClick = {
                        if (name.isBlank()) Toast.makeText(ctx, "Enter a name", Toast.LENGTH_SHORT).show()
                        else onSave(
                            orig.copy(
                                name = name.trim(), type = type.trim(), country = country.trim(),
                                shop = shop.trim(), rating = rating, photo = photo
                            )
                        )
                    }) { Icon(Icons.Default.Check, "Save") }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Red, titleContentColor = Color.White,
                    actionIconContentColor = Color.White, navigationIconContentColor = Color.White
                )
            )
        }
    ) { pad ->
        Column(
            Modifier.padding(pad).imePadding().padding(16.dp).fillMaxSize().verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            val shown = photo
            PhotoView(
                shown,
                Modifier.fillMaxWidth().height(340.dp).let {
                    if (shown != null) it.clickable { Images.searchByImage(ctx, shown) } else it
                }
            )
            if (shown != null) Text("Tap the photo to search it on Google", fontSize = 12.sp, color = Color.Gray)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = {
                    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", camFile)
                    camera.launch(uri)
                }) { Icon(Icons.Default.PhotoCamera, null); Spacer(Modifier.width(6.dp)); Text("Camera") }
                OutlinedButton(onClick = {
                    gallery.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }) { Icon(Icons.Default.PhotoLibrary, null); Spacer(Modifier.width(6.dp)); Text("Gallery") }
            }
            OutlinedTextField(name, { name = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            SuggestField("Country", country, WineCountries) { country = it }
            SuggestField("Shop", shop, Shops) { shop = it }
            Stars(rating, 44.dp) { rating = if (it == rating) it - 1 else it }
            OutlinedTextField(type, { type = it }, label = { Text("Type") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WineTypes.forEach { t ->
                    FilterChip(selected = type == t, onClick = { type = t }, label = { Text(t) })
                }
            }
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete wine?") },
            text = { Text(orig.name) },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete() }) { Text("Delete", color = Red) } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}
