package com.aurora.camera

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.view.ScaleGestureDetector
import android.view.SurfaceView
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.aurora.camera.camera.CameraEngine
import com.aurora.camera.camera.CameraEvent
import com.aurora.camera.camera.CameraStatus
import com.aurora.camera.capabilities.CameraCapability
import com.aurora.camera.capabilities.CameraCapabilityManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() { override fun onCreate(state: Bundle?) { super.onCreate(state); setContent { AuroraApp() } } }

private val Ink = Color(0xFF080A0D); private val Cyan = Color(0xFF79D2FF)
private data class GalleryItem(val uri: Uri, val name: String)

@Composable fun AuroraApp() {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(requiredPermissionsGranted(context)) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted = requiredPermissionsGranted(context) }
    MaterialTheme(colorScheme = darkColorScheme(primary = Cyan, background = Ink, surface = Color(0xFF12161B))) {
        if (granted) MainScreen() else PermissionScreen { launcher.launch(requiredPermissions()) }
    }
}

@Composable private fun PermissionScreen(request: () -> Unit) = Surface(color = Ink, modifier = Modifier.fillMaxSize()) {
    Column(Modifier.padding(32.dp), verticalArrangement = Arrangement.Center) {
        Text("AURORA", style = MaterialTheme.typography.displaySmall, color = Cyan)
        Spacer(Modifier.height(14.dp)); Text("Camera access is required for live preview and photographs. On Android 8–9, local photo storage access is also required to save pictures.")
        Spacer(Modifier.height(24.dp)); Button(onClick = request) { Text("Allow camera") }
    }
}

@Composable private fun MainScreen() {
    val context = LocalContext.current; val engine = remember { CameraEngine(context.applicationContext) }
    var tab by remember { mutableIntStateOf(0) }
    DisposableEffect(Unit) { onDispose { engine.stop() } }
    Scaffold(containerColor = Ink, bottomBar = { NavigationBar(containerColor = Color(0xFF12161B)) {
        listOf(Icons.Default.CameraAlt to "Camera", Icons.Default.PhotoLibrary to "Gallery", Icons.Default.Tune to "Tools").forEachIndexed { index, (icon, label) ->
            NavigationBarItem(selected = tab == index, onClick = { tab = index }, icon = { Icon(icon, label) }, label = { Text(label) })
        }
    } }) { padding -> Box(Modifier.padding(padding).fillMaxSize()) { when (tab) { 0 -> CameraScreen(engine); 1 -> GalleryScreen(context); else -> ToolsScreen(context) } } }
}

@Composable private fun CameraScreen(engine: CameraEngine) {
    val context = LocalContext.current; val lifecycle = LocalLifecycleOwner.current.lifecycle
    val capabilities by produceState(emptyList<CameraCapability>(), context) { value = withContext(Dispatchers.Default) { CameraCapabilityManager(context).discover() } }
    var selected by remember { mutableStateOf<CameraCapability?>(null) }
    val status by engine.status.collectAsState(); val zoom by engine.zoom.collectAsState()
    var message by remember { mutableStateOf<String?>(null) }
    var surface by remember { mutableStateOf<SurfaceView?>(null) }
    DisposableEffect(lifecycle, selected, surface) {
        val observer = LifecycleEventObserver { _, event -> when (event) {
            Lifecycle.Event.ON_START -> selected?.let { camera -> surface?.let { engine.start(it, camera, it.display.rotation) } }
            Lifecycle.Event.ON_STOP -> engine.stop()
            else -> Unit
        } }
        lifecycle.addObserver(observer)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) selected?.let { camera -> surface?.let { engine.start(it, camera, it.display.rotation) } }
        onDispose { lifecycle.removeObserver(observer); engine.stop() }
    }
    LaunchedEffect(engine) { engine.events.collectLatest { event -> message = when (event) { is CameraEvent.PhotoSaved -> "Photo saved"; is CameraEvent.Focused -> if (event.success) "Focus locked" else "Focus unavailable"; is CameraEvent.Failed -> event.message } } }
    LaunchedEffect(capabilities) { if (selected == null) selected = capabilities.firstOrNull { it.facing == "Rear" } ?: capabilities.firstOrNull() }
    if (selected == null) return Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text(if (capabilities.isEmpty()) "Finding cameras…" else "No accessible camera was found.") }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory = { viewContext -> SurfaceView(viewContext).also { view ->
            surface = view
            var lastZoom = 1f
            val scaler = ScaleGestureDetector(viewContext, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
                override fun onScaleBegin(detector: ScaleGestureDetector): Boolean { lastZoom = engine.zoom.value; return selected?.supportsZoom == true }
                override fun onScale(detector: ScaleGestureDetector): Boolean { engine.setZoom(lastZoom * detector.scaleFactor); return true }
            })
            view.setOnTouchListener { v, event ->
                scaler.onTouchEvent(event)
                if (event.action == android.view.MotionEvent.ACTION_UP && !scaler.isInProgress && selected?.supportsTapFocus == true) engine.focusAt(event.x / v.width.coerceAtLeast(1), event.y / v.height.coerceAtLeast(1))
                true
            }
        } }, modifier = Modifier.fillMaxSize())
        Row(Modifier.fillMaxWidth().padding(16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
            AssistChip(onClick = { selected = capabilities.firstOrNull { it.facing != selected?.facing } ?: selected }, label = { Text("Switch") }, leadingIcon = { Icon(Icons.Default.Cameraswitch, null) }, enabled = capabilities.any { it.facing != selected?.facing })
            AssistChip(onClick = engine::toggleTorch, label = { Text("Torch") }, leadingIcon = { Icon(Icons.Default.FlashOn, null) }, enabled = selected?.flashAvailable == true)
        }
        Column(Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(message ?: when (status) { CameraStatus.Ready -> "AUTO · ${"%.1f".format(zoom)}×"; CameraStatus.Opening -> "Opening camera…"; CameraStatus.Capturing -> "Saving photograph…"; is CameraStatus.Error -> (status as CameraStatus.Error).message; else -> "Camera idle" }, color = Color.White)
            Spacer(Modifier.height(12.dp)); FloatingActionButton(onClick = engine::capture, containerColor = Color.White, contentColor = Color.Black, modifier = Modifier.size(76.dp), content = { Icon(Icons.Default.RadioButtonUnchecked, "Capture", Modifier.size(48.dp)) })
        }
    }
}

@Composable private fun GalleryScreen(context: Context) {
    val images by produceState(emptyList<GalleryItem>(), context) { value = withContext(Dispatchers.IO) { loadImages(context) } }
    var selected by remember { mutableStateOf<GalleryItem?>(null) }
    if (selected != null) { FullImage(context, selected!!, { selected = null }); return }
    Column(Modifier.padding(20.dp)) { Text("Gallery", style = MaterialTheme.typography.headlineMedium); Text("Photos saved by Aurora", color = Color.Gray); Spacer(Modifier.height(16.dp))
        if (images.isEmpty()) Text("No Aurora photos yet. Capture one from Camera.", color = Color.Gray) else LazyVerticalGrid(columns = GridCells.Fixed(3), contentPadding = PaddingValues(2.dp)) { items(images, key = { it.uri }) { item -> GalleryThumbnail(context, item, { selected = item }) } }
    }
}

@Composable private fun GalleryThumbnail(context: Context, item: GalleryItem, open: () -> Unit) {
    val bitmap by produceState<Bitmap?>(null, item.uri) { value = withContext(Dispatchers.IO) { thumbnail(context, item.uri, 320) } }
    Box(Modifier.size(116.dp).padding(2.dp).background(Color(0xFF12161B)).clickable(onClick = open), contentAlignment = Alignment.Center) { if (bitmap != null) androidx.compose.foundation.Image(bitmap!!.asImageBitmap(), item.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) else Text("…", color = Color.Gray) }
}

@Composable private fun FullImage(context: Context, item: GalleryItem, close: () -> Unit) {
    val bitmap by produceState<Bitmap?>(null, item.uri) { value = withContext(Dispatchers.IO) { fullImage(context, item.uri) } }
    Box(Modifier.fillMaxSize().background(Color.Black).clickable(onClick = close), contentAlignment = Alignment.Center) { if (bitmap != null) androidx.compose.foundation.Image(bitmap!!.asImageBitmap(), item.name, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) else Text("Unable to load photo", color = Color.White) }
}

private fun requiredPermissions(): Array<String> = if (Build.VERSION.SDK_INT <= 28) arrayOf(Manifest.permission.CAMERA, Manifest.permission.WRITE_EXTERNAL_STORAGE) else arrayOf(Manifest.permission.CAMERA)
private fun requiredPermissionsGranted(context: Context): Boolean = requiredPermissions().all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
private fun loadImages(context: Context): List<GalleryItem> { val result = mutableListOf<GalleryItem>(); val projection = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME)
    val selection = if (Build.VERSION.SDK_INT >= 29) "${MediaStore.Images.Media.RELATIVE_PATH}=?" else "${MediaStore.Images.Media.BUCKET_DISPLAY_NAME}=?"; val selectionArgs = if (Build.VERSION.SDK_INT >= 29) arrayOf("Pictures/Aurora/") else arrayOf("Aurora")
    context.contentResolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, projection, selection, selectionArgs, "${MediaStore.Images.Media.DATE_ADDED} DESC")?.use { cursor -> val id = cursor.getColumnIndexOrThrow(MediaStore.Images.Media._ID); val name = cursor.getColumnIndexOrThrow(MediaStore.Images.Media.DISPLAY_NAME); while (cursor.moveToNext()) result += GalleryItem(Uri.withAppendedPath(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cursor.getLong(id).toString()), cursor.getString(name)) }; return result }
private fun thumbnail(context: Context, uri: Uri, edge: Int): Bitmap? = try { if (Build.VERSION.SDK_INT >= 29) context.contentResolver.loadThumbnail(uri, android.util.Size(edge, edge), null) else context.contentResolver.openInputStream(uri)?.use { stream -> BitmapFactory.decodeStream(stream) } } catch (_: Exception) { null }
private fun fullImage(context: Context, uri: Uri): Bitmap? = try { context.contentResolver.openInputStream(uri)?.use(BitmapFactory::decodeStream) } catch (_: Exception) { null }

@Composable private fun ToolsScreen(context: Context) { val caps by produceState(emptyList<CameraCapability>(), context) { value = withContext(Dispatchers.Default) { CameraCapabilityManager(context).discover() } }; LazyVerticalGrid(columns = GridCells.Fixed(1), Modifier.padding(20.dp)) { item { Text("Camera intelligence", style = MaterialTheme.typography.headlineMedium); Text(if (caps.isEmpty()) "Discovering accessible Camera2 devices…" else "Reported Camera2 capabilities only.", color = Color.Gray); Spacer(Modifier.height(16.dp)) }; items(caps) { cap -> CapabilityCard(cap) } } }
@Composable private fun CapabilityCard(cap: CameraCapability) = Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) { Column(Modifier.padding(14.dp)) { Text(cap.displayName, style = MaterialTheme.typography.titleMedium); Text("${cap.hardwareLevel} · Sensor ${cap.sensorOrientation}°"); Text("RAW ${if (cap.supportsRaw) "available" else "unavailable"} · Manual ${if (cap.supportsManualSensor) "available" else "unavailable"}"); Text("Focus regions ${if (cap.supportsTapFocus) "available" else "unavailable"} · Zoom up to ${"%.1f".format(cap.maxDigitalZoom)}×", color = Color.Gray); Text("JPEG: ${cap.jpegSizes.take(4).joinToString { "${it.width}×${it.height}" }}", color = Color.Gray) } }
