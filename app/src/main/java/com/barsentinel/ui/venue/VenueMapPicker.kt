package com.barsentinel.ui.venue

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.BitmapDrawable
import android.location.Address
import android.location.Geocoder
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.barsentinel.R
import com.barsentinel.ui.components.BentoButton
import com.barsentinel.ui.components.BentoColumnCard
import com.barsentinel.ui.components.BentoIconChip
import com.barsentinel.ui.components.MessageRow
import com.barsentinel.ui.theme.BentoBackground
import com.barsentinel.ui.theme.BentoBorder
import com.barsentinel.ui.theme.BentoInk
import com.barsentinel.ui.theme.BentoMustardInk
import com.barsentinel.ui.theme.BentoMustardSoft
import com.barsentinel.ui.theme.BentoOnTile
import com.barsentinel.ui.theme.BentoSurface
import com.barsentinel.ui.theme.BentoTeal
import com.barsentinel.ui.theme.BentoTealSoft
import com.barsentinel.ui.theme.TextMuted
import com.barsentinel.ui.theme.TextPrimary
import com.barsentinel.ui.theme.TextSecondary
import java.io.File
import java.util.Locale
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.osmdroid.config.Configuration
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.mylocation.GpsMyLocationProvider
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay

/**
 * Live venue map (osmdroid, OpenStreetMap MAPNIK tiles, no API key):
 * a full-screen pin picker for the venue form and a small preview
 * for the venue detail. Tiles load over the internet and are cached
 * by osmdroid in the app cache; with no connection the map area
 * simply stays blank or shows cached tiles, and the picker says so
 * plainly instead of pretending. Attribution is always visible:
 * the osmdroid copyright overlay on the tiles plus a caption.
 *
 * Nothing here invents a place: the pin is exactly where the
 * advocate tapped, and the area suggestion comes from the Android
 * Geocoder for that pin or is honestly reported as not found. The
 * suggestion only fills an empty Area box and stays editable.
 */

/** A usable pin, or null when either half is missing or out of range. */
internal fun validVenuePin(latitude: Double?, longitude: Double?): Pair<Double, Double>? {
    if (latitude == null || longitude == null) return null
    if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null
    if (latitude.isNaN() || longitude.isNaN()) return null
    return latitude to longitude
}

/** Coordinates as shown on screen, e.g. "23.810300, 90.412500". */
@Composable
internal fun venueCoordinatesText(latitude: Double, longitude: Double): String =
    stringResource(
        R.string.venue_map_coordinates,
        String.format(Locale.US, "%.6f", latitude),
        String.format(Locale.US, "%.6f", longitude)
    )

/** Opens the pin in the advocate's maps app. False when none can. */
internal fun openVenueInMaps(context: Context, latitude: Double, longitude: Double): Boolean {
    val uri = Uri.parse("geo:$latitude,$longitude?q=$latitude,$longitude")
    return try {
        context.startActivity(Intent(Intent.ACTION_VIEW, uri))
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: Exception) {
        false
    }
}

private fun configureOsmdroid(context: Context) {
    val config = Configuration.getInstance()
    // OSM tile policy: identify the app, never a library default.
    config.userAgentValue = context.packageName
    // Keep tiles in the app cache: no storage permission, and the
    // system can reclaim them. Set before any MapView is created.
    val basePath = File(context.cacheDir, "osmdroid")
    config.osmdroidBasePath = basePath
    config.osmdroidTileCache = File(basePath, "tiles")
    config.load(
        context,
        context.getSharedPreferences("osmdroid", Context.MODE_PRIVATE)
    )
    // load() may restore a saved user-agent; ours wins.
    config.userAgentValue = context.packageName
    config.osmdroidBasePath = basePath
    config.osmdroidTileCache = File(basePath, "tiles")
}

private fun createVenueMapView(context: Context, interactive: Boolean): MapView {
    configureOsmdroid(context)
    return MapView(context).apply {
        setTileSource(TileSourceFactory.MAPNIK)
        setMultiTouchControls(interactive)
        zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
        minZoomLevel = 4.0
        maxZoomLevel = 19.0
        setUseDataConnection(true)
        // Attribution is the localized caption overlaid by the
        // composables; osmdroid's own copyright overlay would
        // duplicate it in a second corner.
        if (!interactive) {
            isClickable = false
            isFocusable = false
        }
    }
}

/**
 * Teal pin drawn in code: the osmdroid default marker is red, and
 * red in this app means SOS or destructive only.
 */
private fun tealPinDrawable(context: Context): BitmapDrawable {
    val sizePx = (36 * context.resources.displayMetrics.density).toInt().coerceAtLeast(36)
    val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    val centre = sizePx / 2f
    val outer = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.rgb(0x0B, 0x55, 0x63)
        style = Paint.Style.FILL
    }
    val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = sizePx * 0.08f
    }
    val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = android.graphics.Color.WHITE
        style = Paint.Style.FILL
    }
    canvas.drawCircle(centre, centre, centre * 0.82f, outer)
    canvas.drawCircle(centre, centre, centre * 0.82f, ring)
    canvas.drawCircle(centre, centre, centre * 0.30f, dot)
    return BitmapDrawable(context.resources, bitmap)
}

private fun createPinMarker(context: Context, mapView: MapView): Marker =
    Marker(mapView).apply {
        icon = tealPinDrawable(context)
        setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_CENTER)
        setInfoWindow(null)
    }

private fun syncPinMarker(
    mapView: MapView,
    marker: Marker,
    pin: Pair<Double, Double>?
) {
    if (pin == null) {
        mapView.overlays.remove(marker)
    } else {
        marker.position = GeoPoint(pin.first, pin.second)
        if (!mapView.overlays.contains(marker)) {
            mapView.overlays.add(marker)
        }
    }
    mapView.invalidate()
}

/**
 * MapView lifecycle: osmdroid needs onResume/onPause with the
 * screen, and onDetach (plus stopping my-location) when it leaves,
 * or tile threads and GPS outlive the screen.
 */
@Composable
private fun VenueMapLifecycle(
    mapView: MapView,
    myLocationOverlay: MyLocationNewOverlay?
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, mapView) {
        // The screen is usually already RESUMED when the map is
        // created, so ON_RESUME will not fire again for this
        // observer: without this first call osmdroid's tile
        // provider is never resumed and tiles may not load.
        if (lifecycleOwner.lifecycle.currentState
                .isAtLeast(Lifecycle.State.RESUMED)
        ) {
            mapView.onResume()
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            myLocationOverlay?.disableMyLocation()
            mapView.onPause()
            mapView.onDetach()
        }
    }
}

@Composable
private fun OsmAttribution(modifier: Modifier = Modifier) {
    Text(
        stringResource(R.string.venue_map_attribution),
        color = TextSecondary,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(BentoSurface.copy(alpha = 0.85f))
            .padding(horizontal = 8.dp, vertical = 4.dp)
    )
}

private fun hasLocationPermission(context: Context): Boolean {
    val fine = ContextCompat.checkSelfPermission(
        context, Manifest.permission.ACCESS_FINE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED
    val coarse = ContextCompat.checkSelfPermission(
        context, Manifest.permission.ACCESS_COARSE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED
    return fine || coarse
}

private fun isOnline(context: Context): Boolean {
    val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE)
        as? ConnectivityManager ?: return false
    val network = manager.activeNetwork ?: return false
    val capabilities = manager.getNetworkCapabilities(network) ?: return false
    return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}

/**
 * Reverse-geocode one pin with the Android Geocoder. Returns a
 * short area name, or null when there is no geocoder, no result, or
 * any failure — the caller says so plainly, never guesses.
 */
private suspend fun suggestedAreaForPin(
    context: Context,
    latitude: Double,
    longitude: Double
): String? {
    if (!Geocoder.isPresent()) return null
    val locale = context.resources.configuration.locales.get(0) ?: Locale.getDefault()
    val geocoder = Geocoder(context, locale)
    // Bounded: a hung geocoder must not leave the lookup pending
    // forever. Confirm does not wait on it; this only bounds how
    // long the pin card shows the lookup as pending.
    val addresses: List<Address>? = try {
        withTimeoutOrNull(8_000L) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            suspendCancellableCoroutine { continuation ->
                geocoder.getFromLocation(
                    latitude,
                    longitude,
                    1,
                    object : Geocoder.GeocodeListener {
                        override fun onGeocode(results: MutableList<Address>) {
                            if (continuation.isActive) continuation.resume(results)
                        }

                        override fun onError(errorMessage: String?) {
                            if (continuation.isActive) continuation.resume(null)
                        }
                    }
                )
            }
        } else {
            @Suppress("DEPRECATION")
            withContext(Dispatchers.IO) {
                geocoder.getFromLocation(latitude, longitude, 1)
            }
        }
        }
    } catch (_: Exception) {
        null
    }
    val address = addresses?.firstOrNull() ?: return null
    val parts = listOfNotNull(
        address.subLocality,
        address.locality,
        address.adminArea
    ).map { it.trim() }.filter { it.isNotBlank() }.distinct()
    val suggestion = parts.joinToString(", ").take(100).trim()
    return suggestion.ifBlank { null }
}

/**
 * Full-screen pin picker. Confirm returns the pin and, when the
 * Geocoder found one, an area suggestion the form may use to fill
 * an empty Area box. Cancel/back changes nothing.
 */
@Composable
internal fun VenueMapPickerDialog(
    initialLatitude: Double?,
    initialLongitude: Double?,
    onDismiss: () -> Unit,
    onConfirm: (latitude: Double, longitude: Double, suggestedArea: String?) -> Unit
) {
    val context = LocalContext.current
    // Saveable halves, so rotating (or the process dying) with the
    // picker open keeps the pin the advocate already dropped.
    var selectedLatitude by rememberSaveable {
        mutableStateOf(validVenuePin(initialLatitude, initialLongitude)?.first)
    }
    var selectedLongitude by rememberSaveable {
        mutableStateOf(validVenuePin(initialLatitude, initialLongitude)?.second)
    }
    val selected = remember {
        object {
            var value: Pair<Double, Double>?
                get() = validVenuePin(selectedLatitude, selectedLongitude)
                set(pin) {
                    selectedLatitude = pin?.first
                    selectedLongitude = pin?.second
                }
        }
    }
    var suggestedArea by remember { mutableStateOf<String?>(null) }
    var areaLookupDone by remember { mutableStateOf(false) }
    var areaLookupPending by remember { mutableStateOf(false) }
    // Parent scroll is disabled while a finger is on the map, so
    // panning the map never scrolls the dialog column instead.
    var mapTouching by remember { mutableStateOf(false) }
    // Generation guard: a late fix (after timeout, or after the
    // advocate dropped a pin by hand) must never move/drop the pin.
    var locationGeneration by remember { mutableStateOf(0) }
    var findingLocation by remember { mutableStateOf(false) }
    var locationMessageRes by remember { mutableStateOf<Int?>(null) }
    var showRationale by remember { mutableStateOf(false) }
    var pendingDropPin by remember { mutableStateOf(false) }
    var online by remember { mutableStateOf(isOnline(context)) }
    // Keep the offline warning honest if connectivity changes
    // while the picker is open.
    DisposableEffect(context) {
        val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE)
            as? ConnectivityManager
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                online = isOnline(context)
            }

            override fun onLost(network: Network) {
                online = isOnline(context)
            }
        }
        val registered = manager != null && runCatching {
            manager.registerNetworkCallback(NetworkRequest.Builder().build(), callback)
        }.isSuccess
        onDispose {
            if (registered) {
                runCatching { manager?.unregisterNetworkCallback(callback) }
            }
        }
    }

    val mapView = remember { createVenueMapView(context, interactive = true) }
    val marker = remember { createPinMarker(context, mapView) }
    val myLocationOverlay = remember {
        MyLocationNewOverlay(GpsMyLocationProvider(context), mapView)
    }

    VenueMapLifecycle(mapView, myLocationOverlay)

    fun centreOnFix(point: GeoPoint, dropPin: Boolean, generation: Int) {
        if (generation != locationGeneration) return
        findingLocation = false
        // GPS overlay off after the fix: no provider running behind
        // the picker once it has answered.
        myLocationOverlay.disableMyLocation()
        // Age/accuracy gate from the provider's last known location:
        // a stale or very rough fix may centre the map, but must
        // never drop the venue pin.
        val fix = runCatching {
            myLocationOverlay.myLocationProvider.lastKnownLocation
        }.getOrNull()
        val ageMillis = fix?.let {
            System.currentTimeMillis() - it.time
        } ?: Long.MAX_VALUE
        val accuracy = fix?.takeIf { it.hasAccuracy() }?.accuracy
            ?: Float.MAX_VALUE
        val trustworthy = ageMillis in 0..120_000L && accuracy <= 100f
        locationMessageRes = if (dropPin && !trustworthy) {
            R.string.venue_map_location_approximate
        } else {
            null
        }
        mapView.controller.animateTo(point, 16.0, 600L)
        if (dropPin && trustworthy) {
            selected.value = point.latitude to point.longitude
        }
    }

    fun centreOnMyLocation(dropPin: Boolean) {
        if (!hasLocationPermission(context)) {
            pendingDropPin = dropPin
            showRationale = true
            return
        }
        locationMessageRes = null
        findingLocation = true
        pendingDropPin = dropPin
        val generation = ++locationGeneration
        val enabled = try {
            myLocationOverlay.enableMyLocation()
        } catch (_: Exception) {
            false
        }
        if (!enabled) {
            findingLocation = false
            locationMessageRes = R.string.venue_map_location_unavailable
            return
        }
        val existingFix = myLocationOverlay.myLocation
        if (existingFix != null) {
            centreOnFix(existingFix, dropPin, generation)
        } else {
            myLocationOverlay.runOnFirstFix {
                mapView.post {
                    if (generation != locationGeneration) {
                        return@post
                    }
                    val fix = myLocationOverlay.myLocation
                    if (fix != null) {
                        centreOnFix(fix, pendingDropPin, generation)
                    } else if (findingLocation) {
                        findingLocation = false
                        locationMessageRes = R.string.venue_map_location_unavailable
                    }
                }
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val granted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            centreOnMyLocation(pendingDropPin)
        } else {
            findingLocation = false
            locationMessageRes = R.string.venue_map_location_denied
        }
    }

    // Already allowed and no pin yet: open centred on the advocate,
    // without dropping a pin for them. No prompt on open.
    LaunchedEffect(Unit) {
        if (selected.value == null && hasLocationPermission(context)) {
            centreOnMyLocation(dropPin = false)
        }
    }

    // A fix that never arrives must not spin forever.
    LaunchedEffect(findingLocation) {
        if (findingLocation) {
            delay(20_000L)
            if (findingLocation) {
                // Invalidate any fix still in flight: it must not
                // drop a pin after the timeout message.
                locationGeneration++
                findingLocation = false
                // Stop GPS: a fix that never arrived must not keep
                // the provider running behind the picker.
                myLocationOverlay.disableMyLocation()
                locationMessageRes = R.string.venue_map_location_unavailable
            }
        }
    }

    // Area suggestion for the current pin, debounced so dragging the
    // pin around does not hammer the Geocoder.
    LaunchedEffect(selected.value) {
        val pin = selected.value
        suggestedArea = null
        areaLookupDone = false
        areaLookupPending = pin != null
        if (pin != null) {
            delay(600L)
            val suggestion = suggestedAreaForPin(context, pin.first, pin.second)
            if (selected.value == pin) {
                suggestedArea = suggestion
                areaLookupDone = true
                areaLookupPending = false
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        // A dialog is its own window: the Scaffold insets behind it
        // do not apply. decorFitsSystemWindows = false makes the
        // window edge-to-edge and delivers the real system insets,
        // and safeDrawingPadding below keeps the header clear of
        // the status bar and the fixed confirm bar clear of the
        // gesture bar (confirm once sat underneath it, unclickable,
        // with only a fixed bottom padding inside the scroll column).
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
      BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(BentoBackground)
            .safeDrawingPadding()
      ) {
        // Landscape / 200% font: the header, pin card and confirm
        // button together can exceed the height. The header (with
        // close) and the confirm bar below are fixed outside the
        // scroll column, so both stay reachable however tall the
        // middle gets; only the map and pin card scroll, and the
        // map takes a bounded share instead of weight(1f)
        // squeezing the button off screen. The offline banner
        // shrinks the map so the pin card stays in view with it.
        val mapHeight = (maxHeight - if (online) 360.dp else 432.dp)
            .coerceIn(200.dp, 560.dp)
        Column(
            modifier = Modifier
                // align/widthIn before fillMaxSize, or the cap is a no-op.
                .align(Alignment.TopCenter)
                .widthIn(max = 560.dp)
                .fillMaxSize()
                .padding(horizontal = 22.dp)
                .padding(top = 12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.venue_map_title),
                    color = BentoInk,
                    fontSize = 26.sp,
                    lineHeight = 32.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = stringResource(R.string.common_cancel),
                        tint = TextPrimary
                    )
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                stringResource(R.string.venue_map_hint),
                color = TextMuted,
                fontSize = 14.sp,
                lineHeight = 20.sp
            )
            Spacer(modifier = Modifier.height(12.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(
                        rememberScrollState(),
                        enabled = !mapTouching
                    )
            ) {
                if (!online) {
                    MessageRow(
                        icon = Icons.Filled.WarningAmber,
                        title = stringResource(R.string.venue_map_offline),
                        containerColor = BentoMustardSoft,
                        contentColor = BentoMustardInk
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(mapHeight)
                        // Observe touches without consuming them: while
                        // a finger is down on the map the parent column
                        // does not scroll.
                        .pointerInput(Unit) {
                            // Reset in finally as well as on release: if
                            // this scope is cancelled (pointer cancel,
                            // dialog closing mid-touch) mapTouching must
                            // not stick true and leave the column
                            // unscrollable for the rest of the session.
                            try {
                                awaitPointerEventScope {
                                    while (true) {
                                        val event = awaitPointerEvent(
                                            PointerEventPass.Initial
                                        )
                                        mapTouching =
                                            event.type != PointerEventType.Release &&
                                                event.changes.any { it.pressed }
                                    }
                                }
                            } finally {
                                mapTouching = false
                            }
                        }
                        .clip(RoundedCornerShape(24.dp))
                        .border(1.dp, BentoBorder, RoundedCornerShape(24.dp))
                        .background(BentoSurface)
                ) {
                    AndroidView(
                        factory = {
                            // View centre only when there is no pin yet:
                            // Dhaka at city zoom. No pin is implied.
                            val start = selected.value
                            val centre = if (start != null) {
                                GeoPoint(start.first, start.second)
                            } else {
                                GeoPoint(23.8103, 90.4125)
                            }
                            val zoom = if (start != null) 16.0 else 12.0
                            mapView.post {
                                mapView.controller.setZoom(zoom)
                                mapView.controller.setCenter(centre)
                            }
                            if (!mapView.overlays.contains(myLocationOverlay)) {
                                mapView.overlays.add(myLocationOverlay)
                            }
                            val eventsOverlay = MapEventsOverlay(
                                object : MapEventsReceiver {
                                    override fun singleTapConfirmedHelper(
                                        point: GeoPoint
                                    ): Boolean {
                                        // Manual pin wins over any
                                        // my-location fix still in flight.
                                        locationGeneration++
                                        findingLocation = false
                                        myLocationOverlay.disableMyLocation()
                                        selected.value = point.latitude to point.longitude
                                        return true
                                    }

                                    override fun longPressHelper(
                                        point: GeoPoint
                                    ): Boolean {
                                        locationGeneration++
                                        findingLocation = false
                                        myLocationOverlay.disableMyLocation()
                                        selected.value = point.latitude to point.longitude
                                        return true
                                    }
                                }
                            )
                            if (!mapView.overlays.contains(eventsOverlay)) {
                                // First, so taps reach it before the marker.
                                mapView.overlays.add(0, eventsOverlay)
                            }
                            mapView
                        },
                        update = { view ->
                            syncPinMarker(view, marker, selected.value)
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                    OsmAttribution(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(10.dp)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                BentoColumnCard(modifier = Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BentoIconChip(
                            icon = Icons.Filled.Place,
                            containerColor = BentoTealSoft,
                            contentColor = BentoTeal
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            val pin = selected.value
                            Text(
                                if (pin != null) {
                                    venueCoordinatesText(pin.first, pin.second)
                                } else {
                                    stringResource(R.string.venue_map_no_pin)
                                },
                                color = BentoInk,
                                fontSize = 15.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.Bold
                            )
                            when {
                                findingLocation -> Text(
                                    stringResource(R.string.venue_map_finding_location),
                                    color = TextMuted,
                                    fontSize = 13.sp,
                                    lineHeight = 17.sp
                                )
                                locationMessageRes != null -> Text(
                                    stringResource(locationMessageRes!!),
                                    color = BentoMustardInk,
                                    fontSize = 13.sp,
                                    lineHeight = 17.sp
                                )
                                areaLookupPending && pin != null -> Text(
                                    stringResource(
                                        R.string.venue_map_area_lookup_pending
                                    ),
                                    color = TextMuted,
                                    fontSize = 13.sp,
                                    lineHeight = 17.sp
                                )
                                suggestedArea != null -> {
                                    Text(
                                        stringResource(
                                            R.string.venue_map_suggested_area,
                                            suggestedArea!!
                                        ),
                                        color = TextMuted,
                                        fontSize = 13.sp,
                                        lineHeight = 17.sp
                                    )
                                    Text(
                                        stringResource(R.string.venue_map_suggestion_note),
                                        color = TextMuted,
                                        fontSize = 13.sp,
                                        lineHeight = 17.sp
                                    )
                                }
                                areaLookupDone && pin != null -> Text(
                                    stringResource(R.string.venue_map_no_area_found),
                                    color = TextMuted,
                                    fontSize = 13.sp,
                                    lineHeight = 17.sp
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    // Cancel lives in the fixed bottom bar, not here:
                    // inside the scroll column it could sit below the
                    // fold. My location stays with the pin it acts on.
                    TextButton(onClick = { centreOnMyLocation(dropPin = true) }) {
                        Icon(
                            Icons.Filled.MyLocation,
                            contentDescription = null,
                            tint = BentoTeal,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            stringResource(R.string.venue_map_my_location),
                            color = BentoTeal,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))
            }
            // Fixed bottom bar, outside the scroll column: confirm
            // and cancel are always on screen, above the gesture
            // bar (safeDrawingPadding on the container plus this
            // bar's own bottom padding), never below the fold and
            // never overlapped by the map's AndroidView, which is
            // confined to the scroll column above.
            HorizontalDivider(color = BentoBorder)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 16.dp)
            ) {
                TextButton(onClick = onDismiss) {
                    Text(
                        stringResource(R.string.common_cancel),
                        color = TextSecondary,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                BentoButton(
                    // No pin yet: the disabled button says so,
                    // instead of looking tappable and doing nothing.
                    text = stringResource(
                        if (selected.value != null) {
                            R.string.venue_map_confirm
                        } else {
                            R.string.venue_map_no_pin
                        }
                    ),
                    onClick = {
                        val pin = selected.value
                        if (pin != null) {
                            // suggestedArea is null while the lookup
                            // is still pending: confirm with the pin
                            // alone rather than blocking on it.
                            onConfirm(pin.first, pin.second, suggestedArea)
                        }
                    },
                    // Enabled as soon as a pin exists. The area
                    // lookup (up to ~8.6s with its debounce) only
                    // fills the pin card; gating confirm on it made
                    // "Use this place" look unclickable after a tap.
                    enabled = selected.value != null,
                    containerColor = BentoTeal,
                    contentColor = BentoOnTile,
                    modifier = Modifier.weight(1f)
                )
            }
        }
      }
    }

    if (showRationale) {
        AlertDialog(
            modifier = Modifier.safeDrawingPadding().imePadding(),
            properties = DialogProperties(decorFitsSystemWindows = false),
            onDismissRequest = { showRationale = false },
            containerColor = BentoSurface,
            shape = RoundedCornerShape(24.dp),
            title = {
                Text(
                    stringResource(R.string.venue_map_permission_title),
                    color = TextPrimary
                )
            },
            text = {
                Text(
                    stringResource(R.string.venue_map_permission_body),
                    color = TextSecondary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showRationale = false
                        permissionLauncher.launch(
                            arrayOf(
                                Manifest.permission.ACCESS_FINE_LOCATION,
                                Manifest.permission.ACCESS_COARSE_LOCATION
                            )
                        )
                    }
                ) {
                    Text(
                        stringResource(R.string.common_allow),
                        color = BentoTeal,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showRationale = false
                        locationMessageRes = R.string.venue_map_location_denied
                    }
                ) {
                    Text(
                        stringResource(R.string.common_cancel),
                        color = TextSecondary,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        )
    }
}

/**
 * Small non-interactive map preview of a saved pin, for the venue
 * detail. Caller passes a valid pin (see [validVenuePin]).
 */
@Composable
internal fun VenueMapPreview(
    latitude: Double,
    longitude: Double,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    // One MapView for the life of the preview: AndroidView's factory
    // runs once, so a new instance on pin change would never attach.
    // Centre and marker move in update instead.
    val mapView = remember { createVenueMapView(context, interactive = false) }
    val marker = remember(mapView) { createPinMarker(context, mapView) }
    val centredPin = remember { mutableStateOf<Pair<Double, Double>?>(null) }

    VenueMapLifecycle(mapView, myLocationOverlay = null)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(180.dp)
            .clip(RoundedCornerShape(24.dp))
            .border(1.dp, BentoBorder, RoundedCornerShape(24.dp))
            .background(BentoSurface)
    ) {
        AndroidView(
            factory = {
                val centre = GeoPoint(latitude, longitude)
                mapView.post {
                    mapView.controller.setZoom(15.0)
                    mapView.controller.setCenter(centre)
                }
                syncPinMarker(mapView, marker, latitude to longitude)
                mapView
            },
            update = { view ->
                syncPinMarker(view, marker, latitude to longitude)
                // Recomposition alone must not re-post a recentre;
                // only a genuinely different pin moves the preview.
                if (centredPin.value != latitude to longitude) {
                    centredPin.value = latitude to longitude
                    view.post {
                        view.controller.setZoom(15.0)
                        view.controller.setCenter(GeoPoint(latitude, longitude))
                    }
                }
            },
            modifier = Modifier.fillMaxSize()
        )
        OsmAttribution(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp)
        )
    }
}
