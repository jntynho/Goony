package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.R
import com.example.data.local.entity.SettingsEntity
import com.example.data.local.entity.StudioLogoConfig
import com.example.data.local.entity.StudioLogoCorner
import com.example.data.local.entity.defaultStudioLogoConfigFor
import com.example.data.local.entity.normalizeStudioConfigKey
import com.example.data.local.entity.parseCustomCatalogNames
import com.example.data.local.entity.parseStudioLogoConfigs
import com.example.data.local.entity.resolveCatalogDisplayName
import com.example.data.local.entity.serializeStudioLogoConfigs
import android.widget.Toast
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import com.example.network.PornhubPerformerSearchResult
import com.example.network.PornhubScraper
import com.example.network.CustomXhamsterCatalogue
import com.example.network.XhamsterCatalogScraper
import com.example.network.XhamsterPerformerSearchResult
import com.example.network.StashDbApiService
import com.example.ui.MainViewModel
import com.example.ui.components.GroupedCard
import com.example.ui.components.SettingsBottomSheetDragHandle
import com.example.ui.components.SettingsBottomSheetHeader
import com.example.ui.components.SettingsBottomSheetOptionRow
import com.example.ui.components.SettingsDivider
import com.example.ui.components.SettingsExpandableVisibility
import com.example.ui.components.SettingsModalBottomSheet
import com.example.ui.components.SettingsMotion
import com.example.ui.components.SettingsNavigationChevron
import com.example.ui.components.SettingsSectionHeader
import com.example.ui.components.SettingsStudioCircleLogo
import com.example.ui.components.SettingsTokens
import com.example.ui.components.SmoothFluidSlider
import com.example.ui.components.AppSwitch
import com.example.ui.components.VaultDialogShape
import com.example.ui.components.rememberSettingsColors
import com.example.ui.theme.LocalAccentColor
import com.example.ui.theme.LocalBetaTestPrivacy
import com.example.ui.theme.LocalVaultPalette
import com.example.ui.theme.icons.AppIconRole
import com.example.ui.theme.icons.appIcon
import com.example.network.StashScene
import com.example.ui.theme.privacyImageBlur
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

data class ManageableCatalogItem(
    val id: String,
    val title: String,
    val subtitle: String,
    val badge: String,
    val defaultName: String = title
)

data class CustomizableCatalogStudio(
    val key: String,
    val name: String,
    val logoUrl: String?,
    val previewCoverUrl: String? = null,
    val fallbackDrawableRes: Int? = null,
    val sourceLabel: String = "Studio",
    val isJavStash: Boolean = false,
    val previewAspectRatio: Float = if (isJavStash) StashDbApiService.JAVSTASH_COVER_ASPECT_RATIO else (16f / 9f)
)

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun CataloguesManagementSection(
    viewModel: MainViewModel,
    currentSettings: SettingsEntity,
    showAddCatalogueSheet: Boolean = false,
    onDismissAddCatalogueSheet: () -> Unit = {},
    contentTopPadding: androidx.compose.ui.unit.Dp = 12.dp,
    contentBottomPadding: androidx.compose.ui.unit.Dp = 32.dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current

    val allActors by viewModel.allActors.collectAsStateWithLifecycle()
    val allStudios by viewModel.allStudios.collectAsStateWithLifecycle()
    val customPornhubCatalogues by viewModel.customPornhubCatalogues.collectAsStateWithLifecycle()
    val customXhamsterCatalogues by viewModel.customXhamsterCatalogues.collectAsStateWithLifecycle()
    val homeStashScenes by viewModel.homeStashTrendingScenes.collectAsStateWithLifecycle()
    val homeJavStashScenes by viewModel.homeJavStashTrendingScenes.collectAsStateWithLifecycle()
    val homeSexMexScenes by viewModel.homeSexMexLatestScenes.collectAsStateWithLifecycle()
    val savedActorCatalogs by viewModel.savedActorCatalogs.collectAsStateWithLifecycle()
    val savedStudioCatalogs by viewModel.savedStudioCatalogs.collectAsStateWithLifecycle()
    val customPornhubCatalogScenes by viewModel.customPornhubCatalogScenes.collectAsStateWithLifecycle()
    val customXhamsterCatalogScenes by viewModel.customXhamsterCatalogScenes.collectAsStateWithLifecycle()
    val deletedCatalogIds by viewModel.deletedCatalogIds.collectAsStateWithLifecycle()

    // 1. Gather all available catalogues (excluding permanently deleted catalogues)
    val availableCatalogs = remember(allActors, allStudios, customPornhubCatalogues, customXhamsterCatalogues, deletedCatalogIds, accent) {
        val list = mutableListOf<ManageableCatalogItem>()

        list.add(
            ManageableCatalogItem(
                id = "STASHDB_TRENDING",
                title = "StashDB - Trending",
                subtitle = "StashDB  |  Community",
                badge = "Built-in",
                defaultName = "StashDB"
            )
        )

        list.add(
            ManageableCatalogItem(
                id = "JAVSTASH_TRENDING",
                title = "JAVStash - trending",
                subtitle = "JAVStash.org  |  Community",
                badge = "Built-in",
                defaultName = "JAVStash"
            )
        )

        list.add(
            ManageableCatalogItem(
                id = "SEXMEX_LATEST",
                title = "SexMex - Latest",
                subtitle = "SexMex  |  Studio",
                badge = "Built-in",
                defaultName = "SexMex"
            )
        )

        for (phCat in customPornhubCatalogues) {
            list.add(
                ManageableCatalogItem(
                    id = phCat.id,
                    title = "${phCat.modelName} • Latest",
                    subtitle = "PornHub  |  ${phCat.badgeType.ifBlank { "Pornstar" }}",
                    badge = "PornHub",
                    defaultName = phCat.modelName
                )
            )
        }

        for (xhCat in customXhamsterCatalogues) {
            list.add(
                ManageableCatalogItem(
                    id = xhCat.id,
                    title = "${xhCat.modelName} • Latest",
                    subtitle = "xHamster  |  ${xhCat.badgeType.ifBlank { "Pornstar" }}",
                    badge = "xHamster",
                    defaultName = xhCat.modelName
                )
            )
        }

        for (actor in allActors) {
            val isSexMexActor = com.example.network.SexMexScraper.isSexMexActorId(actor.stashDbId)
            val cleanActorTitle = if (isSexMexActor) {
                com.example.network.SexMexScraper.stripSexMexCatalogSuffix(actor.name)
            } else {
                actor.name
            }
            val sourceLabel = when {
                isSexMexActor -> "SexMex  |  Performer"
                actor.isJavStash -> "JAVStash.org  |  Performer"
                else -> "StashDB  |  Performer"
            }
            list.add(
                ManageableCatalogItem(
                    id = "ACTOR:${actor.name}",
                    title = if (isSexMexActor) "$cleanActorTitle - SexMex" else "${actor.name} - Latest",
                    subtitle = sourceLabel,
                    badge = if (isSexMexActor) "SexMex" else "Actor",
                    defaultName = cleanActorTitle
                )
            )
        }

        for (studio in allStudios) {
            val sourceLabel = if (studio.isJavStash) "JAVStash.org  |  Studio" else "StashDB  |  Studio"
            list.add(
                ManageableCatalogItem(
                    id = "STUDIO:${studio.name}",
                    title = "${studio.name} - Latest",
                    subtitle = sourceLabel,
                    badge = "Studio",
                    defaultName = studio.name
                )
            )
        }

        list.filterNot { it.id in deletedCatalogIds }
    }

    val customCatalogNames = remember(currentSettings.customCatalogNamesJson) {
        parseCustomCatalogNames(currentSettings.customCatalogNamesJson)
    }

    // 2. Sort by current saved order
    val sortedInitialList = remember(availableCatalogs, currentSettings.catalogOrder) {
        if (currentSettings.catalogOrder.isEmpty()) {
            availableCatalogs
        } else {
            val orderMap = currentSettings.catalogOrder.mapIndexed { index, id -> id to index }.toMap()
            availableCatalogs.sortedWith(
                compareBy(
                    { orderMap[it.id] ?: (1000 + availableCatalogs.indexOf(it)) },
                    { availableCatalogs.indexOf(it) }
                )
            )
        }
    }

    val catalogList = remember { mutableStateListOf<ManageableCatalogItem>() }
    var draggedItemKey by remember { mutableStateOf<String?>(null) }
    var droppingItemKey by remember { mutableStateOf<String?>(null) }
    val dropSettleOffset = remember { Animatable(0f) }
    var pendingCommittedOrder by remember { mutableStateOf<List<String>?>(null) }
    var grabOffsetInItem by remember { mutableFloatStateOf(0f) }
    var currentPointerY by remember { mutableFloatStateOf(0f) }
    var autoScrollSpeedPxPerSec by remember { mutableFloatStateOf(0f) }
    var lastSwapTimeMs by remember { mutableLongStateOf(0L) }
    var lastSwappedPartnerKey by remember { mutableStateOf<String?>(null) }
    val dragScope = rememberCoroutineScope()

    // Safety timeout in case Room does not re-emit after a committed order
    LaunchedEffect(pendingCommittedOrder) {
        if (pendingCommittedOrder != null) {
            delay(1500L)
            pendingCommittedOrder = null
        }
    }

    // Sync catalogList with sortedInitialList without post-drop snap-back flicker
    LaunchedEffect(sortedInitialList, draggedItemKey == null) {
        if (draggedItemKey != null) return@LaunchedEffect
        val pendingOrder = pendingCommittedOrder
        if (pendingOrder != null) {
            val incomingIds = sortedInitialList.map { it.id }
            val expectedIds = pendingOrder.filter { it in incomingIds.toSet() }
            if (incomingIds == expectedIds) {
                pendingCommittedOrder = null
                if (catalogList.toList() != sortedInitialList) {
                    catalogList.clear()
                    catalogList.addAll(sortedInitialList)
                }
            } else if (incomingIds.toSet() != catalogList.map { it.id }.toSet()) {
                // Membership changed (added/deleted catalogue): apply incoming immediately
                pendingCommittedOrder = null
                catalogList.clear()
                catalogList.addAll(sortedInitialList)
            } else {
                // Same membership while Room catches up: keep local drag order, refresh item metadata only
                val incomingById = sortedInitialList.associateBy { it.id }
                for (i in catalogList.indices) {
                    val fresh = incomingById[catalogList[i].id]
                    if (fresh != null && fresh != catalogList[i]) {
                        catalogList[i] = fresh
                    }
                }
            }
            return@LaunchedEffect
        }
        if (catalogList.toList() != sortedInitialList) {
            catalogList.clear()
            catalogList.addAll(sortedInitialList)
        }
    }

    val listState = com.example.ui.components.rememberRestorableLazyListState(
        scrollKey = "settings_catalogues_list",
        viewModel = viewModel,
        itemCount = catalogList.size
    )
    val currentSettingsUpdated by rememberUpdatedState(currentSettings)
    val disabledSet = remember(currentSettings.disabledCatalogIds) {
        currentSettings.disabledCatalogIds.toSet()
    }

    val studioLogoConfigs = remember(currentSettings.studioLogoConfigsJson) {
        parseStudioLogoConfigs(currentSettings.studioLogoConfigsJson)
    }

    val pendingLandscapeTarget by viewModel.pendingLandscapeLogoEditTarget.collectAsStateWithLifecycle()
    var deepLinkedStudio by remember { mutableStateOf<CustomizableCatalogStudio?>(null) }

    // Gather all studios available across catalogues (SexMex, PornHub, Saved Studios, studios in active home catalogues, any previously customized studios, and any deep-linked card studio)
    val customizableStudios = remember(
        allStudios,
        homeStashScenes,
        homeJavStashScenes,
        homeSexMexScenes,
        savedActorCatalogs,
        savedStudioCatalogs,
        customPornhubCatalogScenes,
        customXhamsterCatalogScenes,
        studioLogoConfigs,
        deepLinkedStudio
    ) {
        val map = LinkedHashMap<String, CustomizableCatalogStudio>()

        // 1. SexMex, PornHub & xHamster catalogue logos
        val sexMexSaved = allStudios.firstOrNull { it.name.equals("SexMex", ignoreCase = true) }
        val sexMexLatestCover = homeSexMexScenes.firstOrNull { !it.coverUrl.isNullOrBlank() }?.coverUrl?.trim()
        map["sexmex"] = CustomizableCatalogStudio(
            key = "sexmex",
            name = "SexMex",
            logoUrl = (sexMexSaved?.logoUrl ?: sexMexSaved?.imageUrl)?.trim()?.takeIf { it.isNotEmpty() }
                ?: com.example.network.SexMexScraper.SEXMEX_LOGO_URL,
            previewCoverUrl = sexMexLatestCover,
            fallbackDrawableRes = R.drawable.ic_sexmex,
            sourceLabel = "Built-in Catalogue"
        )

        val phLatestCover = customPornhubCatalogScenes.values.flatten()
            .firstOrNull { !it.coverUrl.isNullOrBlank() }?.coverUrl?.trim()
        map["pornhub"] = CustomizableCatalogStudio(
            key = "pornhub",
            name = "PornHub",
            logoUrl = PornhubScraper.PORNHUB_LANDSCAPE_LOGO_URL,
            previewCoverUrl = phLatestCover,
            fallbackDrawableRes = null,
            sourceLabel = "PornHub Model Catalogues"
        )

        val xhLatestCover = customXhamsterCatalogScenes.values.flatten()
            .firstOrNull { !it.coverUrl.isNullOrBlank() }?.coverUrl?.trim()
        map["xhamster"] = CustomizableCatalogStudio(
            key = "xhamster",
            name = "xHamster",
            logoUrl = XhamsterCatalogScraper.XHAMSTER_LOGO_URL,
            previewCoverUrl = xhLatestCover,
            fallbackDrawableRes = null,
            sourceLabel = "xHamster Profile Catalogues"
        )

        // 2. Saved Studios (each has a dedicated Studio catalogue rail)
        for (studio in allStudios) {
            val sName = studio.name.trim()
            val sKey = normalizeStudioConfigKey(sName)
            if (sKey.isEmpty()) continue
            val logo = (studio.logoUrl ?: studio.imageUrl)?.trim()?.takeIf { it.isNotEmpty() }
            val existing = map[sKey]
            val isJav = studio.isJavStash || (existing?.isJavStash == true)
            map[sKey] = CustomizableCatalogStudio(
                key = sKey,
                name = existing?.name ?: sName,
                logoUrl = logo ?: existing?.logoUrl,
                previewCoverUrl = existing?.previewCoverUrl,
                fallbackDrawableRes = existing?.fallbackDrawableRes,
                sourceLabel = "Saved Studio Catalogue",
                isJavStash = isJav,
                previewAspectRatio = if (isJav) StashDbApiService.JAVSTASH_COVER_ASPECT_RATIO else (16f / 9f)
            )
        }

        // 3. Studios present in active Home catalogues (StashDB Trending, JAVStash Trending, Saved Actor rails, Saved Studio rails)
        val allCatalogScenes = buildList {
            addAll(homeStashScenes)
            addAll(homeJavStashScenes)
            addAll(homeSexMexScenes)
            savedStudioCatalogs.values.forEach { addAll(it) }
            savedActorCatalogs.values.forEach { addAll(it) }
            customPornhubCatalogScenes.values.forEach { addAll(it) }
            customXhamsterCatalogScenes.values.forEach { addAll(it) }
        }
        for (scene in allCatalogScenes) {
            val sName = scene.studioName?.trim().orEmpty()
            val sKey = normalizeStudioConfigKey(sName)
            if (sKey.isEmpty()) continue
            val sLogo = scene.studioLogo?.trim()?.takeIf { it.isNotEmpty() }
            val sCover = scene.coverUrl?.trim()?.takeIf { it.isNotEmpty() }
            val existing = map[sKey]
            if (existing == null) {
                map[sKey] = CustomizableCatalogStudio(
                    key = sKey,
                    name = sName,
                    logoUrl = sLogo,
                    previewCoverUrl = sCover,
                    sourceLabel = "Catalogue Studio",
                    isJavStash = scene.isJavStash
                )
            } else {
                val updatedLogo = if (existing.logoUrl.isNullOrBlank() && !sLogo.isNullOrBlank()) sLogo else existing.logoUrl
                val updatedCover = if (existing.previewCoverUrl.isNullOrBlank() && !sCover.isNullOrBlank()) sCover else existing.previewCoverUrl
                val isJav = existing.isJavStash || scene.isJavStash
                if (updatedLogo != existing.logoUrl || updatedCover != existing.previewCoverUrl || (scene.isJavStash && !existing.isJavStash)) {
                    map[sKey] = existing.copy(
                        logoUrl = updatedLogo,
                        previewCoverUrl = updatedCover,
                        isJavStash = isJav,
                        previewAspectRatio = if (isJav) StashDbApiService.JAVSTASH_COVER_ASPECT_RATIO else (16f / 9f)
                    )
                }
            }
        }

        // 4. Ensure any previously customized studio in studioLogoConfigs is always listed even before feeds finish loading
        for (customKey in studioLogoConfigs.keys) {
            val normKey = normalizeStudioConfigKey(customKey)
            if (normKey.isNotEmpty() && !map.containsKey(normKey)) {
                val displayTitle = normKey.split(" ").joinToString(" ") { word ->
                    word.replaceFirstChar { ch -> if (ch.isLowerCase()) ch.titlecase() else ch.toString() }
                }
                map[normKey] = CustomizableCatalogStudio(
                    key = normKey,
                    name = displayTitle,
                    logoUrl = StashDbApiService.getCachedStudioLogo(displayTitle),
                    previewCoverUrl = StashDbApiService.getCachedStudioLatestCover(displayTitle),
                    sourceLabel = "Customized Studio"
                )
            }
        }

        // 5. Ensure any studio deep-linked from a card long-press is always included with the tapped card cover preview
        deepLinkedStudio?.let { linked ->
            val existing = map[linked.key]
            map[linked.key] = if (existing != null) {
                existing.copy(
                    logoUrl = linked.logoUrl ?: existing.logoUrl,
                    previewCoverUrl = linked.previewCoverUrl ?: existing.previewCoverUrl,
                    fallbackDrawableRes = existing.fallbackDrawableRes ?: linked.fallbackDrawableRes,
                    isJavStash = existing.isJavStash || linked.isJavStash
                )
            } else {
                linked
            }
        }

        map.values.toList()
    }

    var selectedStudioForLogoDialog by remember { mutableStateOf<CustomizableCatalogStudio?>(null) }
    val landscapeSectionBringIntoView = remember { BringIntoViewRequester() }
    val studioLogoListState = com.example.ui.components.rememberRestorableLazyListState(
        scrollKey = "settings_studio_logos_list",
        viewModel = viewModel,
        itemCount = customizableStudios.size
    )
    val studioBatchSize = 6
    var loadedStudioCount by remember {
        mutableIntStateOf(minOf(studioBatchSize, customizableStudios.size.coerceAtLeast(studioBatchSize)))
    }

    LaunchedEffect(pendingLandscapeTarget) {
        val target = viewModel.consumePendingLandscapeLogoEditTarget() ?: return@LaunchedEffect
        val key = normalizeStudioConfigKey(target.studioName)
        if (key.isEmpty()) return@LaunchedEffect

        val resolvedLogo = target.logoUrl
            ?: StashDbApiService.getCachedStudioLogo(target.studioName)
            ?: when (key) {
                "sexmex" -> com.example.network.SexMexScraper.SEXMEX_LOGO_URL
                "pornhub" -> PornhubScraper.PORNHUB_LANDSCAPE_LOGO_URL
                "xhamster" -> XhamsterCatalogScraper.XHAMSTER_LOGO_URL
                else -> null
            }
        val fallbackRes = if (resolvedLogo.isNullOrBlank() && target.studioName.equals("SexMex", ignoreCase = true)) {
            R.drawable.ic_sexmex
        } else {
            null
        }
        val builtItem = CustomizableCatalogStudio(
            key = key,
            name = target.studioName,
            logoUrl = resolvedLogo,
            previewCoverUrl = target.previewCoverUrl,
            fallbackDrawableRes = fallbackRes,
            sourceLabel = if (target.isJavStash) "JAVStash Studio" else "Selected Card Studio",
            isJavStash = target.isJavStash
        )
        deepLinkedStudio = builtItem
        kotlinx.coroutines.yield()

        val matchedIdx = customizableStudios.indexOfFirst { it.key == key }
        val resolvedIdx = matchedIdx.coerceAtLeast(0)
        val dialogItem = if (matchedIdx >= 0) customizableStudios[matchedIdx] else builtItem
        if (loadedStudioCount <= resolvedIdx + 1) {
            loadedStudioCount = maxOf(loadedStudioCount, resolvedIdx + 2)
        }
        selectedStudioForLogoDialog = dialogItem
        delay(160L)
        try {
            landscapeSectionBringIntoView.bringIntoView()
            studioLogoListState.scrollToItem(resolvedIdx)
        } catch (_: Exception) {
        }
    }

    fun toggleCatalogVisibility(catalogId: String, shouldBeVisible: Boolean) {
        val currentDisabled = currentSettingsUpdated.disabledCatalogIds.toMutableSet()
        if (shouldBeVisible) {
            currentDisabled.remove(catalogId)
        } else {
            currentDisabled.add(catalogId)
        }
        viewModel.updateSettings(
            currentSettingsUpdated.copy(disabledCatalogIds = currentDisabled.toList())
        )
    }

    fun commitNewOrder() {
        val newOrder = catalogList.map { it.id }
        if (newOrder != currentSettingsUpdated.catalogOrder) {
            pendingCommittedOrder = newOrder
            viewModel.updateSettings(currentSettingsUpdated.copy(catalogOrder = newOrder))
        }
    }

    fun computeClampedTranslationY(activeKey: String): Float {
        val currentInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == activeKey } ?: return 0f
        val viewportStart = listState.layoutInfo.viewportStartOffset.toFloat()
        val viewportEnd = (listState.layoutInfo.viewportEndOffset - currentInfo.size).toFloat()
            .coerceAtLeast(viewportStart)
        val clampedTop = (currentPointerY - grabOffsetInItem).coerceIn(viewportStart, viewportEnd)
        return clampedTop - currentInfo.offset.toFloat()
    }

    fun checkAndPerformSwap(activeKey: String) {
        val visibleItems = listState.layoutInfo.visibleItemsInfo
        val currentInfo = visibleItems.firstOrNull { it.key == activeKey } ?: return
        val currentIndex = catalogList.indexOfFirst { it.id == activeKey }
        if (currentIndex == -1) return

        // Guard against stale layoutInfo before Compose completes the layout pass after a swap
        if (currentInfo.index != currentIndex) return

        val viewportStart = listState.layoutInfo.viewportStartOffset.toFloat()
        val viewportEnd = (listState.layoutInfo.viewportEndOffset - currentInfo.size).toFloat()
            .coerceAtLeast(viewportStart)
        val desiredTopY = (currentPointerY - grabOffsetInItem).coerceIn(viewportStart, viewportEnd)
        val draggedCenterY = desiredTopY + (currentInfo.size / 2f)
        val currentCenterY = currentInfo.offset + (currentInfo.size / 2f)

        val movingDown = draggedCenterY > currentCenterY
        val movingUp = draggedCenterY < currentCenterY
        if (!movingDown && !movingUp) return

        val candidateIndex = if (movingDown) currentIndex + 1 else currentIndex - 1
        if (candidateIndex !in catalogList.indices) return
        val candidateKey = catalogList[candidateIndex].id
        val targetInfo = visibleItems.firstOrNull { it.key == candidateKey && it.index == candidateIndex } ?: return

        val targetCenterY = targetInfo.offset + (targetInfo.size / 2f)
        val hysteresisPx = (targetInfo.size * 0.14f).coerceAtLeast(6f)
        val crossed = if (movingDown) {
            draggedCenterY >= (targetCenterY + hysteresisPx)
        } else {
            draggedCenterY <= (targetCenterY - hysteresisPx)
        }
        if (!crossed) return

        // Prevent rapid ping-pong swaps with the exact same neighbor within 48ms
        val nowMs = android.os.SystemClock.uptimeMillis()
        if (lastSwappedPartnerKey == candidateKey && (nowMs - lastSwapTimeMs) < 48L) {
            return
        }

        // Preserve LazyColumn scroll anchor when swapping across index 0 to prevent the famous index-0 jump bug
        val touchesFirstItem = currentIndex == 0 || candidateIndex == 0
        val savedFirstIndex = listState.firstVisibleItemIndex
        val savedFirstOffset = listState.firstVisibleItemScrollOffset

        catalogList.move(currentIndex, candidateIndex)
        if (touchesFirstItem && savedFirstIndex == 0) {
            listState.requestScrollToItem(savedFirstIndex, savedFirstOffset)
        }
        lastSwapTimeMs = nowMs
        lastSwappedPartnerKey = candidateKey
        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    fun updatePointerPosition(activeKey: String, newPointerY: Float) {
        val viewportStart = listState.layoutInfo.viewportStartOffset.toFloat()
        val viewportEnd = listState.layoutInfo.viewportEndOffset.toFloat()
        currentPointerY = if (viewportEnd > viewportStart) {
            newPointerY.coerceIn(viewportStart - 24f, viewportEnd + 24f)
        } else {
            newPointerY
        }
        checkAndPerformSwap(activeKey)

        val currentInfo = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == activeKey }
        if (currentInfo != null) {
            val viewportHeight = (viewportEnd - viewportStart).coerceAtLeast(1f)
            val itemTop = (currentPointerY - grabOffsetInItem).coerceIn(
                viewportStart,
                (viewportEnd - currentInfo.size).coerceAtLeast(viewportStart)
            )
            val itemBottom = itemTop + currentInfo.size
            val edgeThreshold = with(density) { 64.dp.toPx() }.coerceAtMost(viewportHeight * 0.30f)
            val maxSpeedPxPerSec = with(density) { 460.dp.toPx() }

            autoScrollSpeedPxPerSec = when {
                itemBottom > (viewportEnd - edgeThreshold) && listState.canScrollForward -> {
                    val ratio = ((itemBottom - (viewportEnd - edgeThreshold)) / edgeThreshold.coerceAtLeast(1f))
                        .coerceIn(0.18f, 1.0f)
                    ratio * maxSpeedPxPerSec
                }
                itemTop < (viewportStart + edgeThreshold) && listState.canScrollBackward -> {
                    val ratio = (((viewportStart + edgeThreshold) - itemTop) / edgeThreshold.coerceAtLeast(1f))
                        .coerceIn(0.18f, 1.0f)
                    -ratio * maxSpeedPxPerSec
                }
                else -> 0f
            }
        } else {
            autoScrollSpeedPxPerSec = 0f
        }
    }

    fun stopDrag() {
        autoScrollSpeedPxPerSec = 0f
        val activeKey = draggedItemKey ?: return
        val residualDeltaY = computeClampedTranslationY(activeKey)
        draggedItemKey = null
        lastSwappedPartnerKey = null
        commitNewOrder()

        if (abs(residualDeltaY) > 1f) {
            droppingItemKey = activeKey
            dragScope.launch {
                try {
                    dropSettleOffset.snapTo(residualDeltaY)
                    dropSettleOffset.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(
                            dampingRatio = 0.86f,
                            stiffness = Spring.StiffnessMediumLow
                        )
                    )
                } finally {
                    if (droppingItemKey == activeKey) {
                        droppingItemKey = null
                    }
                }
            }
        } else {
            droppingItemKey = null
        }
    }

    // Frame-rate independent smooth auto-scroll (consistent speed across 60Hz / 90Hz / 120Hz displays)
    LaunchedEffect(draggedItemKey) {
        val activeKey = draggedItemKey ?: return@LaunchedEffect
        var lastFrameNanos = 0L
        while (draggedItemKey == activeKey) {
            val frameNanos = withFrameNanos { it }
            if (lastFrameNanos != 0L) {
                val speed = autoScrollSpeedPxPerSec
                if (speed != 0f) {
                    val dtSec = ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                    val scrolled = listState.scrollBy(speed * dtSec)
                    if (scrolled != 0f) {
                        checkAndPerformSwap(activeKey)
                    } else {
                        autoScrollSpeedPxPerSec = 0f
                    }
                }
            }
            lastFrameNanos = frameNanos
        }
    }

    // Touch zone constants:
    // - Rightmost 58.dp is the 3-line drag handle (immediate drag)
    // - Preceding 78.dp is the visibility Switch (excluded from drag gestures so toggles are 100% responsive)
    val handleZoneWidthPx = with(density) { 58.dp.toPx() }
    val switchAndHandleZoneWidthPx = with(density) { 136.dp.toPx() }
    val isAnyDragActiveState by rememberUpdatedState(draggedItemKey != null)
    val swipeScope = rememberCoroutineScope()
    var pendingDeleteCatalogue by remember { mutableStateOf<ManageableCatalogItem?>(null) }
    var renamingCatalogue by remember { mutableStateOf<ManageableCatalogItem?>(null) }
    val settingsColors = rememberSettingsColors()
    val outerCardShape = RoundedCornerShape(SettingsTokens.CardRadius)
    val opaqueCardRowBg = settingsColors.cardContainer

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .background(settingsColors.background)
    ) {
        // Allow the reorderable catalogues card height to extend slightly past the middle of the screen (~62% max)
        val maxCardHeight = (maxHeight - contentTopPadding).coerceAtLeast(240.dp) * 0.62f

        val pageScrollState = com.example.ui.components.rememberRestorableScrollState(
            scrollKey = "settings_catalogues_page_scroll",
            viewModel = viewModel
        )

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(pageScrollState, enabled = draggedItemKey == null)
                .padding(top = contentTopPadding, bottom = contentBottomPadding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 600.dp)
                    .padding(horizontal = SettingsTokens.PageGutter),
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
            // 1. Reorderable Catalogues Card
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = maxCardHeight)
                    .clip(outerCardShape),
                shape = outerCardShape,
                colors = CardDefaults.cardColors(containerColor = opaqueCardRowBg),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
                border = null
            ) {
                LazyColumn(
                    state = listState,
                    userScrollEnabled = draggedItemKey == null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .pointerInput(handleZoneWidthPx, switchAndHandleZoneWidthPx) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val hitItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { info ->
                                    down.position.y.toInt() in info.offset..(info.offset + info.size)
                                } ?: return@awaitEachGesture

                                val key = hitItem.key as? String ?: return@awaitEachGesture
                                val excludedControlsWidthPx = switchAndHandleZoneWidthPx
                                val isTouchOnDragHandle = down.position.x >= (size.width - handleZoneWidthPx)
                                val isTouchOnRightControls = !isTouchOnDragHandle && down.position.x >= (size.width - excludedControlsWidthPx)

                                // Never intercept touches on Switch so clicks/toggles work effortlessly
                                if (isTouchOnRightControls) return@awaitEachGesture

                                val startPoint = if (isTouchOnDragHandle) {
                                    down.consume()
                                    down.position
                                } else {
                                    val longPress = awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
                                    longPress.consume()
                                    longPress.position
                                }

                                val latestHitItem = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: hitItem
                                droppingItemKey = null
                                grabOffsetInItem = (startPoint.y - latestHitItem.offset.toFloat())
                                    .coerceIn(0f, latestHitItem.size.toFloat().coerceAtLeast(1f))
                                currentPointerY = startPoint.y
                                lastSwappedPartnerKey = null
                                draggedItemKey = key
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)

                                try {
                                    drag(down.id) { change ->
                                        change.consume()
                                        updatePointerPosition(key, change.position.y)
                                    }
                                } finally {
                                    stopDrag()
                                }
                            }
                        }
                        .testTag("catalogues_management_list"),
                    contentPadding = PaddingValues(vertical = 0.dp),
                    verticalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    itemsIndexed(catalogList, key = { _, item -> item.id }) { index, item ->
                        val isBeingDragged = draggedItemKey == item.id
                        val isSettlingDrop = !isBeingDragged && droppingItemKey == item.id
                        val isElevatedDrag = isBeingDragged || isSettlingDrop
                        val isVisible = !disabledSet.contains(item.id)
                        val rank = index + 1
                        val customName = customCatalogNames[item.id]
                        val displayTitle = if (!customName.isNullOrBlank()) {
                            customName
                        } else if (currentSettings.hideHomeCatalogSortLabels) {
                            item.defaultName
                        } else {
                            item.title
                        }
                        val displaySubtitle = if (!customName.isNullOrBlank()) {
                            "${item.subtitle}  •  ${item.defaultName}"
                        } else {
                            item.subtitle
                        }

                        // Bidirectional horizontal swipe-to-delete state (strictly disabled during vertical drag reorder)
                        val swipeOffsetX = remember(item.id) { Animatable(0f) }
                        var rowWidthPx by remember(item.id) { mutableFloatStateOf(0f) }
                        var armedForDelete by remember(item.id) { mutableStateOf(false) }

                        LaunchedEffect(isBeingDragged) {
                            if (isBeingDragged && swipeOffsetX.value != 0f) {
                                armedForDelete = false
                                swipeOffsetX.snapTo(0f)
                            }
                        }

                        val minThresholdPx = with(density) { 88.dp.toPx() }
                        val maxThresholdPx = with(density) { 132.dp.toPx() }
                        val swipeThresholdPx = if (rowWidthPx > 0f) {
                            (rowWidthPx * 0.30f).coerceIn(minThresholdPx, maxThresholdPx)
                        } else {
                            minThresholdPx
                        }
                        val maxSwipePx = if (rowWidthPx > 0f) {
                            (rowWidthPx * 0.44f).coerceAtLeast(swipeThresholdPx + 24f)
                        } else {
                            maxThresholdPx + 32f
                        }

                        val currentSwipeX = swipeOffsetX.value
                        val absSwipeX = abs(currentSwipeX)
                        val revealProgress = (absSwipeX / swipeThresholdPx).coerceIn(0f, 1f)
                        val isArmedNow = absSwipeX >= swipeThresholdPx
                        val deleteIconScale by animateFloatAsState(
                            targetValue = when {
                                isArmedNow -> 1.14f
                                revealProgress > 0.15f -> 0.84f + (0.16f * revealProgress)
                                else -> 0.78f
                            },
                            animationSpec = com.example.ui.components.AppMotion.DefaultFloatSpec,
                            label = "catalog_swipe_delete_icon_scale"
                        )

                        val dragScale by animateFloatAsState(
                            targetValue = if (isBeingDragged) 1.015f else 1f,
                            animationSpec = spring(
                                dampingRatio = 0.82f,
                                stiffness = Spring.StiffnessMediumLow
                            ),
                            label = "catalog_drag_scale"
                        )
                        val dragShadowElevationPx = with(density) { if (isBeingDragged) 10.dp.toPx() else 0f }

                        val rankBadgeBg by animateColorAsState(
                            targetValue = if (isBeingDragged) {
                                accent
                            } else {
                                settingsColors.buttonContainer
                            },
                            animationSpec = com.example.ui.components.AppMotion.DefaultColorSpec,
                            label = "catalog_rank_badge_bg"
                        )
                        val rankBadgeTextColor by animateColorAsState(
                            targetValue = if (isBeingDragged) {
                                Color.White
                            } else if (isVisible) {
                                settingsColors.textPrimary
                            } else {
                                settingsColors.textSecondary
                            },
                            animationSpec = com.example.ui.components.AppMotion.DefaultColorSpec,
                            label = "catalog_rank_badge_text"
                        )

                        val placementModifier = if (isElevatedDrag) {
                            Modifier.zIndex(10f)
                        } else {
                            Modifier
                                .zIndex(0f)
                                .animateItem(
                                    fadeInSpec = null,
                                    fadeOutSpec = null,
                                    placementSpec = spring(
                                        dampingRatio = 0.88f,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                )
                        }

                        // IMPORTANT: graphicsLayer MUST come BEFORE background(opaqueCardRowBg, RectangleShape)
                        // so the 100% opaque edge-to-edge rectangular background moves WITH the dragged item!
                        Box(
                            modifier = placementModifier
                                .fillMaxWidth()
                                .onSizeChanged { rowWidthPx = it.width.toFloat() }
                                .graphicsLayer {
                                    translationY = when {
                                        isBeingDragged -> computeClampedTranslationY(item.id)
                                        isSettlingDrop -> dropSettleOffset.value
                                        else -> 0f
                                    }
                                    scaleX = dragScale
                                    scaleY = dragScale
                                    shadowElevation = dragShadowElevationPx
                                    alpha = 1f
                                    shape = RectangleShape
                                    clip = !isBeingDragged
                                }
                                .background(color = opaqueCardRowBg, shape = RectangleShape)
                                .pointerInput(item.id) {
                                    var allowHorizontalSwipe = true
                                    detectHorizontalDragGestures(
                                        onDragStart = { startOffset ->
                                            // Ignore drags starting on right switch/handle controls or while reordering
                                            allowHorizontalSwipe = !isAnyDragActiveState &&
                                                startOffset.x < (size.width - switchAndHandleZoneWidthPx)
                                            armedForDelete = false
                                        },
                                        onHorizontalDrag = { change, dragAmount ->
                                            if (!allowHorizontalSwipe || isAnyDragActiveState) return@detectHorizontalDragGestures
                                            change.consume()
                                            val current = swipeOffsetX.value
                                            val resistance = if (abs(current) > swipeThresholdPx) 0.35f else 1f
                                            val target = (current + dragAmount * resistance)
                                                .coerceIn(-maxSwipePx, maxSwipePx)
                                            val crossedNow = abs(target) >= swipeThresholdPx
                                            if (crossedNow && !armedForDelete) {
                                                armedForDelete = true
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            } else if (!crossedNow && armedForDelete) {
                                                armedForDelete = false
                                            }
                                            swipeScope.launch {
                                                swipeOffsetX.snapTo(target)
                                            }
                                        },
                                        onDragEnd = {
                                            if (!allowHorizontalSwipe) return@detectHorizontalDragGestures
                                            val shouldConfirmDelete = !isAnyDragActiveState &&
                                                abs(swipeOffsetX.value) >= swipeThresholdPx
                                            armedForDelete = false
                                            swipeScope.launch {
                                                swipeOffsetX.animateTo(
                                                    targetValue = 0f,
                                                    animationSpec = com.example.ui.components.AppMotion.DefaultFloatSpec
                                                )
                                            }
                                            if (shouldConfirmDelete) {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                pendingDeleteCatalogue = item
                                            }
                                        },
                                        onDragCancel = {
                                            armedForDelete = false
                                            swipeScope.launch {
                                                swipeOffsetX.animateTo(
                                                    targetValue = 0f,
                                                    animationSpec = com.example.ui.components.AppMotion.DefaultFloatSpec
                                                )
                                            }
                                        }
                                    )
                                }
                                .testTag("catalog_manage_row_${item.id}")
                        ) {
                            // Predictive Swipe-to-Delete reveal backdrop (supports both Left & Right swipe)
                            if (absSwipeX > 0.5f && !isBeingDragged) {
                                val swipingRight = currentSwipeX > 0f
                                val dangerBgAlpha = (0.14f + 0.78f * revealProgress).coerceIn(0f, 0.94f)
                                val foregroundContentColor = if (revealProgress > 0.55f) {
                                    Color.White
                                } else {
                                    settingsColors.danger
                                }
                                Box(
                                    modifier = Modifier
                                        .matchParentSize()
                                        .background(settingsColors.danger.copy(alpha = dangerBgAlpha))
                                        .padding(horizontal = 20.dp),
                                    contentAlignment = if (swipingRight) Alignment.CenterStart else Alignment.CenterEnd
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        modifier = Modifier.graphicsLayer {
                                            scaleX = deleteIconScale
                                            scaleY = deleteIconScale
                                            alpha = (revealProgress * 1.25f).coerceIn(0f, 1f)
                                        }
                                    ) {
                                        if (!swipingRight) {
                                            Text(
                                                text = if (isArmedNow) "Release to Delete" else "Delete",
                                                color = foregroundContentColor,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1
                                            )
                                        }
                                        Icon(
                                            imageVector = appIcon(AppIconRole.DELETE),
                                            contentDescription = "Delete $displayTitle",
                                            tint = foregroundContentColor,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        if (swipingRight) {
                                            Text(
                                                text = if (isArmedNow) "Release to Delete" else "Delete",
                                                color = foregroundContentColor,
                                                fontSize = 13.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }

                            // Foreground Catalogue Row (slides smoothly on GPU during horizontal swipe)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .graphicsLayer {
                                        translationX = if (isBeingDragged) 0f else currentSwipeX
                                    }
                                    .background(opaqueCardRowBg)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 16.dp, end = 14.dp, top = 11.dp, bottom = 11.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    // Tappable Left + Middle area (Rank + Title/Subtitle) -> opens Rename Catalogue sheet
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable(
                                                enabled = !isAnyDragActiveState && absSwipeX < 2f
                                            ) {
                                                renamingCatalogue = item
                                            }
                                            .padding(end = 10.dp, top = 2.dp, bottom = 2.dp)
                                            .testTag("catalog_rename_trigger_${item.id}"),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        // Left Circular Rank Indicator (1, 2, 3...) with smooth animated rank transitions during drag
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .graphicsLayer { alpha = if (isVisible || isBeingDragged) 1f else 0.62f }
                                                .clip(CircleShape)
                                                .background(rankBadgeBg)
                                                .testTag("catalog_rank_badge_${item.id}"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            AnimatedContent(
                                                targetState = rank,
                                                transitionSpec = {
                                                    val movingDown = targetState > initialState
                                                    val enter = slideInVertically(
                                                        animationSpec = com.example.ui.components.AppMotion.DefaultIntOffsetSpec
                                                    ) { h -> if (movingDown) h / 2 else -h / 2 } +
                                                        com.example.ui.components.AppMotion.DefaultFadeIn
                                                    val exit = slideOutVertically(
                                                        animationSpec = com.example.ui.components.AppMotion.DefaultIntOffsetSpec
                                                    ) { h -> if (movingDown) -h / 2 else h / 2 } +
                                                        com.example.ui.components.AppMotion.DefaultFadeOut
                                                    (enter togetherWith exit) using SizeTransform(clip = false)
                                                },
                                                label = "catalog_rank_number_transition"
                                            ) { displayedRank ->
                                                Text(
                                                    text = displayedRank.toString(),
                                                    color = rankBadgeTextColor,
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    maxLines = 1
                                                )
                                            }
                                        }

                                        Spacer(modifier = Modifier.width(12.dp))

                                        // Middle Column: Display Name + Source | Type
                                        Column(
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text(
                                                text = displayTitle,
                                                color = if (isVisible) palette.textPrimary else palette.textPrimary.copy(alpha = 0.72f),
                                                fontSize = 15.5.sp,
                                                fontWeight = FontWeight.Medium,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )

                                            Spacer(modifier = Modifier.height(2.dp))

                                            Text(
                                                text = displaySubtitle,
                                                color = palette.textSecondary,
                                                fontSize = 12.5.sp,
                                                lineHeight = 16.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                    }

                                    // Right Controls: App Toggle Switch + 3-bar Drag Handle
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        AppSwitch(
                                            checked = isVisible,
                                            onCheckedChange = { checked ->
                                                toggleCatalogVisibility(item.id, checked)
                                            },
                                            modifier = Modifier.testTag("catalog_visibility_switch_${item.id}")
                                        )

                                        Box(
                                            modifier = Modifier
                                                .size(42.dp)
                                                .testTag("drag_handle_${item.id}"),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = appIcon(AppIconRole.DRAG_HANDLE),
                                                contentDescription = "Drag to reorder $displayTitle",
                                                tint = if (isBeingDragged) accent else palette.textSecondary.copy(alpha = 0.85f),
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 1.5 Home Display & Release Visibility
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SettingsSectionHeader(text = "Home Display & Visibility")

                GroupedCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .clickable {
                                viewModel.setHideHomeCatalogSortLabels(!currentSettingsUpdated.hideHomeCatalogSortLabels)
                            }
                            .padding(horizontal = 20.dp, vertical = 14.dp)
                            .testTag("hide_home_sort_labels_row"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 16.dp)
                        ) {
                            Text(
                                text = "Hide Sort Labels on Home",
                                color = palette.textPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Hide \"Latest\", \"Trending\", and sort labels from catalogue titles on Home",
                                color = palette.textSecondary,
                                fontSize = 12.5.sp,
                                lineHeight = 17.sp
                            )
                        }
                        AppSwitch(
                            checked = currentSettingsUpdated.hideHomeCatalogSortLabels,
                            onCheckedChange = { enabled ->
                                viewModel.setHideHomeCatalogSortLabels(enabled)
                            },
                            modifier = Modifier.testTag("hide_home_sort_labels_switch")
                        )
                    }

                    SettingsDivider()

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = 56.dp)
                            .clickable {
                                viewModel.setHideUpcomingJavScenes(!currentSettingsUpdated.hideUpcomingJavScenes)
                            }
                            .padding(horizontal = 20.dp, vertical = 14.dp)
                            .testTag("hide_upcoming_scenes_row"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 16.dp)
                        ) {
                            Text(
                                text = "Hide Upcoming Releases",
                                color = palette.textPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "Hide scenes scheduled for future release dates across feeds and saved catalogs",
                                color = palette.textSecondary,
                                fontSize = 12.5.sp,
                                lineHeight = 17.sp
                            )
                        }
                        AppSwitch(
                            checked = currentSettingsUpdated.hideUpcomingJavScenes,
                            onCheckedChange = { enabled ->
                                viewModel.setHideUpcomingJavScenes(enabled)
                            },
                            modifier = Modifier.testTag("hide_upcoming_scenes_switch")
                        )
                    }
                }
            }

            // 2. Logo on Landscape & Details Show Options + Per-Studio Placement/Size Customization
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .bringIntoViewRequester(landscapeSectionBringIntoView),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SettingsSectionHeader(text = "Landscape Card Logo")

                GroupedCard {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                val nextVal = !currentSettingsUpdated.logoOnLandscape
                                viewModel.updateSettings(currentSettingsUpdated.copy(logoOnLandscape = nextVal))
                            }
                            .padding(horizontal = 20.dp, vertical = 15.dp)
                            .testTag("logo_on_landscape_row"),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 16.dp)
                        ) {
                            Text(
                                text = "Logo on Landscape",
                                color = palette.textPrimary,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = "Display studio logo on 16:9 cards in Home, Actor & Studio (Bottom Left default)",
                                color = palette.textSecondary,
                                fontSize = 13.sp,
                                lineHeight = 17.sp
                            )
                        }

                        AppSwitch(
                            checked = currentSettings.logoOnLandscape,
                            onCheckedChange = { checked ->
                                viewModel.updateSettings(currentSettingsUpdated.copy(logoOnLandscape = checked))
                            },
                            modifier = Modifier.testTag("logo_on_landscape_switch")
                        )
                    }

                    SettingsExpandableVisibility(
                        visible = currentSettings.logoOnLandscape && customizableStudios.isNotEmpty(),
                        label = "catalogues_logo_on_landscape_list"
                    ) {
                        var isLoadingMoreStudios by remember { mutableStateOf(false) }

                        LaunchedEffect(customizableStudios.size) {
                            if (loadedStudioCount < studioBatchSize && customizableStudios.isNotEmpty()) {
                                loadedStudioCount = minOf(studioBatchSize, customizableStudios.size)
                            }
                        }

                        val displayedStudios = remember(customizableStudios, loadedStudioCount) {
                            customizableStudios.take(loadedStudioCount.coerceAtMost(customizableStudios.size))
                        }
                        val hasMoreStudios = displayedStudios.size < customizableStudios.size
                        val totalStudiosState by rememberUpdatedState(customizableStudios.size)
                        val displayedCountState by rememberUpdatedState(displayedStudios.size)

                        LaunchedEffect(studioLogoListState) {
                            snapshotFlow {
                                val layoutInfo = studioLogoListState.layoutInfo
                                val lastVisibleIdx = layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
                                Triple(lastVisibleIdx, displayedCountState, totalStudiosState)
                            }.collect { (lastVisibleIdx, currentDisplayed, totalCount) ->
                                if (currentDisplayed < totalCount &&
                                    lastVisibleIdx >= (currentDisplayed - 2).coerceAtLeast(0) &&
                                    !isLoadingMoreStudios
                                ) {
                                    isLoadingMoreStudios = true
                                    delay(160L)
                                    loadedStudioCount = (loadedStudioCount + studioBatchSize).coerceAtMost(totalCount)
                                    isLoadingMoreStudios = false
                                }
                            }
                        }

                        fun toggleStudioLogoEnabled(studioKey: String, enabled: Boolean) {
                            val updatedMap = parseStudioLogoConfigs(currentSettingsUpdated.studioLogoConfigsJson).toMutableMap()
                            val existing = updatedMap[studioKey] ?: defaultStudioLogoConfigFor(studioKey)
                            val nextConfig = existing.copy(enabled = enabled)
                            if (nextConfig.isDefaultFor(studioKey)) {
                                updatedMap.remove(studioKey)
                            } else {
                                updatedMap[studioKey] = nextConfig
                            }
                            viewModel.updateSettings(
                                currentSettingsUpdated.copy(
                                    studioLogoConfigsJson = serializeStudioLogoConfigs(updatedMap)
                                )
                            )
                        }

                        Column(modifier = Modifier.fillMaxWidth()) {
                            SettingsDivider()

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 6.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Studio Logo Position & Size (${displayedStudios.size}/${customizableStudios.size})",
                                    color = palette.textMuted,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold
                                )

                                if (studioLogoConfigs.isNotEmpty()) {
                                    Text(
                                        text = "Reset All",
                                        color = accent,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                viewModel.updateSettings(
                                                    currentSettingsUpdated.copy(studioLogoConfigsJson = "{}")
                                                )
                                            }
                                            .padding(horizontal = 6.dp, vertical = 2.dp)
                                            .testTag("reset_all_studio_logos_button")
                                    )
                                }
                            }

                            LazyColumn(
                                state = studioLogoListState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = maxCardHeight)
                                    .testTag("studio_logo_lazy_list"),
                                contentPadding = PaddingValues(vertical = 0.dp)
                            ) {
                                itemsIndexed(
                                    items = displayedStudios,
                                    key = { _, studioItem -> studioItem.key }
                                ) { idx, studioItem ->
                                    val cfg = studioLogoConfigs[studioItem.key] ?: defaultStudioLogoConfigFor(studioItem.key)
                                    val isLogoEnabled = cfg.enabled
                                    val pct = (cfg.scale * 100f).roundToInt().coerceAtLeast(1)
                                    val shadowPct = (cfg.shadowIntensity * 100f).roundToInt()
                                    val xPct = (cfg.xPos * 100f).roundToInt()
                                    val yPct = (cfg.yPos * 100f).roundToInt()
                                    val isCustomized = studioLogoConfigs.containsKey(studioItem.key)

                                    Column(modifier = Modifier.fillMaxWidth()) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable {
                                                    selectedStudioForLogoDialog = studioItem
                                                }
                                                .padding(start = 20.dp, end = 14.dp, top = 11.dp, bottom = 11.dp)
                                                .testTag("customize_studio_logo_${studioItem.key}"),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Column(
                                                modifier = Modifier
                                                    .weight(1f)
                                                    .padding(end = 10.dp)
                                            ) {
                                                Text(
                                                    text = studioItem.name,
                                                    color = if (isLogoEnabled) palette.textPrimary else palette.textPrimary.copy(alpha = 0.62f),
                                                    fontSize = 15.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Spacer(modifier = Modifier.height(2.dp))
                                                Text(
                                                    text = if (isLogoEnabled) {
                                                        "${cfg.corner.label} ($xPct%, $yPct%)  •  Size $pct%  •  Shadow $shadowPct%"
                                                    } else {
                                                        "Disabled  •  ${cfg.corner.label} ($xPct%, $yPct%)  •  Size $pct%"
                                                    },
                                                    color = when {
                                                        !isLogoEnabled -> palette.textMuted
                                                        isCustomized -> accent
                                                        else -> palette.textSecondary
                                                    },
                                                    fontSize = 12.2.sp,
                                                    fontWeight = if (isCustomized && isLogoEnabled) FontWeight.SemiBold else FontWeight.Normal,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }

                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                StudioSmallLogoPreview(
                                                    studioItem = studioItem,
                                                    stashDbApiKey = if (studioItem.isJavStash) {
                                                        currentSettings.javstashApiKey.ifBlank { com.example.data.TestDefaults.JAVSTASH_KEY }
                                                    } else {
                                                        currentSettings.stashDbApiKey
                                                    },
                                                    isEnabled = isLogoEnabled
                                                )

                                                AppSwitch(
                                                    checked = isLogoEnabled,
                                                    onCheckedChange = { checked ->
                                                        toggleStudioLogoEnabled(studioItem.key, checked)
                                                    },
                                                    modifier = Modifier.testTag("studio_logo_switch_${studioItem.key}")
                                                )

                                                SettingsNavigationChevron()
                                            }
                                        }

                                        if (idx < displayedStudios.lastIndex || hasMoreStudios) {
                                            SettingsDivider()
                                        }
                                    }
                                }

                                if (hasMoreStudios || isLoadingMoreStudios) {
                                    item(key = "studio_logo_lazy_loader_footer") {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable(enabled = !isLoadingMoreStudios) {
                                                    loadedStudioCount = (loadedStudioCount + studioBatchSize)
                                                        .coerceAtMost(customizableStudios.size)
                                                }
                                                .padding(horizontal = 20.dp, vertical = 12.dp)
                                                .testTag("studio_logo_lazy_loading_indicator"),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            CircularProgressIndicator(
                                                color = accent,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text(
                                                text = "Loading more catalogues (${displayedStudios.size}/${customizableStudios.size})...",
                                                color = palette.textSecondary,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            }
        }
    }

    // Rename Catalogue Modal Bottom Sheet (applies on Home & syncs with Account)
    renamingCatalogue?.let { targetCat ->
        val existingCustomName = customCatalogNames[targetCat.id]
        var draftName by remember(targetCat.id, existingCustomName) {
            mutableStateOf(existingCustomName ?: targetCat.defaultName)
        }
        val commitRename = {
            val trimmed = draftName.trim()
            val valueToSave = if (trimmed.isEmpty() || trimmed.equals(targetCat.defaultName, ignoreCase = false)) {
                null
            } else {
                trimmed
            }
            viewModel.updateCustomCatalogName(targetCat.id, valueToSave)
            renamingCatalogue = null
        }

        SettingsModalBottomSheet(
            title = "Rename Catalogue",
            subtitle = "Default: ${targetCat.defaultName}",
            onDismissRequest = { renamingCatalogue = null },
            colors = settingsColors,
            modifier = Modifier.testTag("catalog_rename_bottom_sheet")
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { draftName = it },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("catalog_rename_input"),
                    placeholder = {
                        Text(
                            text = targetCat.defaultName,
                            color = palette.textMuted,
                            fontSize = 14.sp
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = palette.textPrimary,
                        unfocusedTextColor = palette.textPrimary,
                        focusedContainerColor = settingsColors.cardContainer,
                        unfocusedContainerColor = settingsColors.cardContainer,
                        focusedBorderColor = accent,
                        unfocusedBorderColor = palette.border,
                        cursorColor = accent
                    ),
                    trailingIcon = {
                        if (draftName.isNotEmpty()) {
                            IconButton(
                                onClick = { draftName = "" },
                                modifier = Modifier.testTag("catalog_rename_clear_button")
                            ) {
                                Icon(
                                    imageVector = appIcon(AppIconRole.CANCEL_CLOSE),
                                    contentDescription = "Clear name",
                                    tint = palette.textMuted,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { commitRename() })
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!existingCustomName.isNullOrBlank()) {
                        OutlinedButton(
                            onClick = {
                                viewModel.updateCustomCatalogName(targetCat.id, null)
                                renamingCatalogue = null
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("catalog_rename_reset_button"),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, palette.border)
                        ) {
                            Text(
                                text = "Reset",
                                color = palette.textPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp
                            )
                        }
                    } else {
                        OutlinedButton(
                            onClick = { renamingCatalogue = null },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("catalog_rename_cancel_button"),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, palette.border)
                        ) {
                            Text(
                                text = "Cancel",
                                color = palette.textPrimary,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp
                            )
                        }
                    }

                    Button(
                        onClick = commitRename,
                        modifier = Modifier
                            .weight(1.35f)
                            .height(48.dp)
                            .testTag("catalog_rename_save_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = accent,
                            contentColor = Color.White
                        )
                    ) {
                        Text(
                            text = "Save",
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        }
    }

    // Delete Custom Catalogue Confirmation Bottom Sheet
    pendingDeleteCatalogue?.let { targetCat ->
        val deleteDisplayName = resolveCatalogDisplayName(targetCat.id, targetCat.defaultName, customCatalogNames)
        com.example.ui.components.SettingsConfirmBottomSheet(
            title = "Delete Catalogue",
            subtitle = deleteDisplayName,
            message = "Remove \"$deleteDisplayName\" from your catalogues list and Home screen?",
            confirmLabel = "Delete",
            cancelLabel = "Cancel",
            isDanger = true,
            dismissOnConfirm = true,
            iconRole = AppIconRole.DELETE,
            confirmTestTag = "confirm_delete_catalogue_button",
            onConfirm = {
                viewModel.deleteManagedCatalogue(targetCat.id)
                Toast.makeText(context, "Catalogue removed", Toast.LENGTH_SHORT).show()
            },
            onDismissRequest = { pendingDeleteCatalogue = null },
            colors = settingsColors,
            modifier = Modifier.testTag("confirm_delete_catalogue_dialog")
        )
    }

    // Add Catalogue Expandable ModalBottomSheet (Pornhub & xHamster Performers Search)
    if (showAddCatalogueSheet) {
        AddCatalogueBottomSheet(
            viewModel = viewModel,
            existingPornhubCatalogues = customPornhubCatalogues,
            existingXhamsterCatalogues = customXhamsterCatalogues,
            onDismiss = {
                viewModel.resetPornhubPerformerSearch()
                viewModel.resetXhamsterPerformerSearch()
                onDismissAddCatalogueSheet()
            }
        )
    }

    // 3. Live Preview Studio Logo Customizer Modal Bottom Sheet
    selectedStudioForLogoDialog?.let { targetStudio ->
        val currentCfg = studioLogoConfigs[targetStudio.key] ?: defaultStudioLogoConfigFor(targetStudio.key)
        StudioLogoCustomizerBottomSheet(
            studioItem = targetStudio,
            initialConfig = currentCfg,
            stashDbApiKey = if (targetStudio.isJavStash) {
                currentSettings.javstashApiKey.ifBlank { com.example.data.TestDefaults.JAVSTASH_KEY }
            } else {
                currentSettings.stashDbApiKey
            },
            isBetaTest = LocalBetaTestPrivacy.current,
            onDismiss = { selectedStudioForLogoDialog = null },
            onSave = { updatedConfig ->
                val updatedMap = parseStudioLogoConfigs(currentSettingsUpdated.studioLogoConfigsJson).toMutableMap()
                if (updatedConfig.isDefaultFor(targetStudio.key)) {
                    updatedMap.remove(targetStudio.key)
                } else {
                    updatedMap[targetStudio.key] = updatedConfig
                }
                viewModel.updateSettings(
                    currentSettingsUpdated.copy(
                        studioLogoConfigsJson = serializeStudioLogoConfigs(updatedMap)
                    )
                )
                selectedStudioForLogoDialog = null
            }
        )
    }
}

@Composable
private fun StudioSmallLogoPreview(
    studioItem: CustomizableCatalogStudio,
    stashDbApiKey: String,
    isEnabled: Boolean = true,
    asCircle: Boolean = false,
    circleSize: androidx.compose.ui.unit.Dp = 44.dp
) {
    val context = LocalContext.current
    val palette = LocalVaultPalette.current
    val settingsColors = rememberSettingsColors()
    var resolvedLogoUrl by remember(studioItem.key, studioItem.logoUrl) {
        mutableStateOf(
            studioItem.logoUrl?.takeIf { it.isNotBlank() }
                ?: StashDbApiService.getCachedStudioLogo(studioItem.name)
        )
    }

    LaunchedEffect(studioItem.name, studioItem.logoUrl, studioItem.isJavStash) {
        if (resolvedLogoUrl.isNullOrBlank()) {
            // Small debounce so fast scrolling in LazyColumn only resolves visible items
            delay(90L)
            resolvedLogoUrl = StashDbApiService.resolveStudioLogoFromStashDb(
                studioName = studioItem.name,
                apiKey = stashDbApiKey,
                isJavStash = studioItem.isJavStash
            )
        }
    }

    val containerModifier = if (asCircle) {
        Modifier
            .size(circleSize)
            .graphicsLayer { alpha = if (isEnabled) 1f else 0.45f }
            .clip(CircleShape)
            .background(if (settingsColors.isLight) Color(0xFF1F222A) else Color(0xFF181A20))
            .border(1.dp, settingsColors.divider, CircleShape)
            .padding(7.dp)
    } else {
        Modifier
            .width(52.dp)
            .height(28.dp)
            .graphicsLayer { alpha = if (isEnabled) 1f else 0.45f }
    }

    Box(
        modifier = containerModifier,
        contentAlignment = Alignment.Center
    ) {
        val cleanUrl = resolvedLogoUrl?.trim().orEmpty()
        if (cleanUrl.isNotEmpty()) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(cleanUrl)
                    .crossfade(false)
                    .allowHardware(true)
                    .build(),
                contentDescription = studioItem.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        } else if (studioItem.fallbackDrawableRes != null) {
            androidx.compose.foundation.Image(
                painter = painterResource(id = studioItem.fallbackDrawableRes),
                contentDescription = studioItem.name,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = studioItem.name.take(3).uppercase(),
                color = if (asCircle) Color.White else palette.textSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

private enum class SceneCardActionsStep {
    MENU,
    DOWNLOAD_SCENE,
    LOGO_CUSTOMIZER,
    CONFIRM_BLOCK
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SceneCardStudioActionsBottomSheet(
    studioName: String,
    logoStudioItem: CustomizableCatalogStudio,
    initialLogoConfig: StudioLogoConfig = StudioLogoConfig(),
    stashDbApiKey: String,
    isLogoVisibleOnCard: Boolean,
    isBetaTest: Boolean = false,
    isSceneSaved: Boolean = false,
    onToggleSaveScene: (() -> Unit)? = null,
    onDownloadScene: (() -> Unit)? = null,
    onEnterDownloadStep: (() -> Unit)? = null,
    onExitDownloadStep: (() -> Unit)? = null,
    inlineDownloadContent: (@Composable (onBackToMenu: () -> Unit, onClose: () -> Unit) -> Unit)? = null,
    removableCatalogTitle: String? = null,
    onRemoveCatalogue: (() -> Unit)? = null,
    onSaveLogoConfig: (StudioLogoConfig) -> Unit = {},
    onConfirmBlockStudio: () -> Unit,
    onDismiss: () -> Unit
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var currentStep by remember(studioName, logoStudioItem.key) {
        mutableStateOf(SceneCardActionsStep.MENU)
    }

    val handleBackToMenu: () -> Unit = {
        if (currentStep == SceneCardActionsStep.DOWNLOAD_SCENE) {
            onExitDownloadStep?.invoke()
        }
        currentStep = SceneCardActionsStep.MENU
    }

    val sheetColors = rememberSettingsColors()
    com.example.ui.components.UnifiedAnimatedBottomSheet(
        onDismissRequest = {
            if (currentStep == SceneCardActionsStep.DOWNLOAD_SCENE) {
                onExitDownloadStep?.invoke()
            }
            onDismiss()
        },
        containerColor = sheetColors.background,
        contentColor = sheetColors.textPrimary,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        scrimColor = Color.Black.copy(alpha = if (sheetColors.isLight) 0.40f else 0.65f),
        dragHandle = { SettingsBottomSheetDragHandle(colors = sheetColors) },
        modifier = Modifier.testTag("scene_card_actions_bottom_sheet")
    ) {
        BackHandler(enabled = currentStep != SceneCardActionsStep.MENU) {
            handleBackToMenu()
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(animationSpec = com.example.ui.components.AppMotion.DefaultIntSizeSpec)
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .padding(horizontal = SettingsTokens.PageGutter)
                .padding(top = 4.dp, bottom = 16.dp)
        ) {
            AnimatedContent(
                targetState = currentStep,
                transitionSpec = {
                    val expanding = targetState != SceneCardActionsStep.MENU
                    val enter = com.example.ui.components.AppMotion.DefaultFadeIn +
                        slideInVertically(com.example.ui.components.AppMotion.DefaultIntOffsetSpec) {
                            if (expanding) it / 10 else -it / 10
                        }
                    val exit = com.example.ui.components.AppMotion.DefaultFadeOut +
                        slideOutVertically(com.example.ui.components.AppMotion.DefaultIntOffsetSpec) {
                            if (expanding) -it / 10 else it / 10
                        }
                    (enter togetherWith exit) using SizeTransform(
                        clip = false,
                        sizeAnimationSpec = { _, _ -> com.example.ui.components.AppMotion.DefaultIntSizeSpec }
                    )
                },
                label = "scene_card_actions_step_transition"
            ) { step ->
                when (step) {
                    SceneCardActionsStep.MENU -> {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            SettingsBottomSheetHeader(
                                title = "Quick Actions",
                                subtitle = studioName.takeIf { it.isNotBlank() },
                                leadingAction = if (studioName.isNotBlank()) {
                                    {
                                        StudioSmallLogoPreview(
                                            studioItem = logoStudioItem,
                                            stashDbApiKey = stashDbApiKey,
                                            isEnabled = true,
                                            asCircle = true,
                                            circleSize = 44.dp
                                        )
                                    }
                                } else {
                                    null
                                },
                                onClose = onDismiss,
                                colors = sheetColors
                            )

                            GroupedCard(colors = sheetColors) {
                                if (onToggleSaveScene != null) {
                                    SettingsBottomSheetOptionRow(
                                        title = if (isSceneSaved) "Remove from Saved" else "Add to Saved",
                                        subtitle = if (isSceneSaved) "Saved in your Vault" else "Save this scene to your Vault",
                                        iconRole = AppIconRole.BOOKMARK,
                                        trailing = if (isSceneSaved) {
                                            {
                                                Icon(
                                                    imageVector = appIcon(AppIconRole.CHECK_CIRCLE, isActive = true),
                                                    contentDescription = "Saved",
                                                    tint = accent,
                                                    modifier = Modifier.size(20.dp)
                                                )
                                            }
                                        } else {
                                            null
                                        },
                                        onClick = onToggleSaveScene,
                                        colors = sheetColors,
                                        modifier = Modifier.testTag("scene_actions_toggle_save")
                                    )
                                    SettingsDivider(colors = sheetColors)
                                }

                                if (inlineDownloadContent != null || onDownloadScene != null) {
                                    SettingsBottomSheetOptionRow(
                                        title = "Download",
                                        subtitle = "Choose quality & add to offline downloads",
                                        iconRole = AppIconRole.DOWNLOAD,
                                        showChevron = inlineDownloadContent != null,
                                        onClick = {
                                            if (inlineDownloadContent != null) {
                                                onEnterDownloadStep?.invoke()
                                                currentStep = SceneCardActionsStep.DOWNLOAD_SCENE
                                            } else {
                                                onDownloadScene?.invoke()
                                            }
                                        },
                                        colors = sheetColors,
                                        modifier = Modifier.testTag("scene_actions_download")
                                    )
                                    if (studioName.isNotBlank()) {
                                        SettingsDivider(colors = sheetColors)
                                    }
                                }

                                if (studioName.isNotBlank()) {
                                    SettingsBottomSheetOptionRow(
                                        title = "Logo On Landscape",
                                        subtitle = if (isLogoVisibleOnCard) "Visible on cards" else "Hidden on cards",
                                        iconRole = AppIconRole.IMAGE,
                                        trailing = {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                Text(
                                                    text = if (isLogoVisibleOnCard) "On" else "Off",
                                                    color = if (isLogoVisibleOnCard) accent else sheetColors.textSecondary,
                                                    fontSize = 13.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                SettingsNavigationChevron()
                                            }
                                        },
                                        onClick = { currentStep = SceneCardActionsStep.LOGO_CUSTOMIZER },
                                        colors = sheetColors,
                                        modifier = Modifier.testTag("scene_actions_logo_on_landscape")
                                    )
                                }
                            }

                            if (onRemoveCatalogue != null || studioName.isNotBlank()) {
                                GroupedCard(colors = sheetColors) {
                                    if (onRemoveCatalogue != null) {
                                        SettingsBottomSheetOptionRow(
                                            title = "Remove This Catalogue",
                                            subtitle = removableCatalogTitle?.takeIf { it.isNotBlank() }?.let {
                                                "Remove \"$it\" from Home"
                                            } ?: "Remove this catalogue from Home",
                                            iconRole = AppIconRole.DELETE,
                                            danger = true,
                                            onClick = onRemoveCatalogue,
                                            colors = sheetColors,
                                            modifier = Modifier.testTag("scene_actions_remove_catalogue")
                                        )
                                        if (studioName.isNotBlank()) {
                                            SettingsDivider(colors = sheetColors)
                                        }
                                    }

                                    if (studioName.isNotBlank()) {
                                        SettingsBottomSheetOptionRow(
                                            title = "Block Studio",
                                            subtitle = "Hide all scenes from this studio",
                                            iconRole = AppIconRole.SETTINGS_FILTER,
                                            danger = true,
                                            showChevron = true,
                                            onClick = { currentStep = SceneCardActionsStep.CONFIRM_BLOCK },
                                            colors = sheetColors,
                                            modifier = Modifier.testTag("scene_actions_block_studio")
                                        )
                                    }
                                }
                            }
                        }
                    }

                    SceneCardActionsStep.DOWNLOAD_SCENE -> {
                        inlineDownloadContent?.invoke(handleBackToMenu, onDismiss)
                    }

                    SceneCardActionsStep.LOGO_CUSTOMIZER -> {
                        StudioLogoCustomizerContent(
                            studioItem = logoStudioItem,
                            initialConfig = initialLogoConfig,
                            stashDbApiKey = stashDbApiKey,
                            isBetaTest = isBetaTest,
                            onDismiss = onDismiss,
                            onSave = onSaveLogoConfig,
                            onBack = { currentStep = SceneCardActionsStep.MENU },
                            modifier = Modifier.testTag("studio_logo_customizer_dialog")
                        )
                    }

                    SceneCardActionsStep.CONFIRM_BLOCK -> {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("scene_actions_block_confirm_panel"),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            SettingsBottomSheetHeader(
                                title = "Block Studio",
                                subtitle = "Confirm hiding this studio from feeds",
                                leadingAction = {
                                    Box(
                                        modifier = Modifier
                                            .size(SettingsTokens.TopBarButtonSize)
                                            .clip(CircleShape)
                                            .background(sheetColors.buttonContainer)
                                            .clickable { currentStep = SceneCardActionsStep.MENU }
                                            .testTag("scene_actions_block_back_button"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = appIcon(AppIconRole.BACK),
                                            contentDescription = "Back",
                                            tint = sheetColors.textPrimary,
                                            modifier = Modifier.size(SettingsTokens.TopBarButtonIconSize)
                                        )
                                    }
                                },
                                onClose = onDismiss,
                                colors = sheetColors
                            )

                            GroupedCard(colors = sheetColors) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        StudioSmallLogoPreview(
                                            studioItem = logoStudioItem,
                                            stashDbApiKey = stashDbApiKey,
                                            isEnabled = true,
                                            asCircle = true,
                                            circleSize = 40.dp
                                        )
                                        Text(
                                            text = studioName,
                                            color = sheetColors.danger,
                                            fontSize = 15.5.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                    Text(
                                        text = "All scenes and future results from \"$studioName\" will be filtered out across your feeds. You can unblock it anytime in Settings.",
                                        color = sheetColors.textSecondary,
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Button(
                                    onClick = { currentStep = SceneCardActionsStep.MENU },
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = sheetColors.buttonContainer,
                                        contentColor = sheetColors.textPrimary
                                    ),
                                    elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("scene_actions_cancel_block_button")
                                ) {
                                    Text(
                                        text = "Cancel",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }

                                Button(
                                    onClick = onConfirmBlockStudio,
                                    shape = CircleShape,
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = sheetColors.danger,
                                        contentColor = Color.White
                                    ),
                                    elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .defaultMinSize(minHeight = 48.dp)
                                        .testTag("scene_actions_confirm_block_button")
                                ) {
                                    Text(
                                        text = "Block Studio",
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudioLogoCustomizerBottomSheet(
    studioItem: CustomizableCatalogStudio,
    initialConfig: StudioLogoConfig,
    stashDbApiKey: String,
    isBetaTest: Boolean,
    onDismiss: () -> Unit,
    onSave: (StudioLogoConfig) -> Unit
) {
    val sheetColors = rememberSettingsColors()
    com.example.ui.components.UnifiedAnimatedBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = sheetColors.background,
        contentColor = sheetColors.textPrimary,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        scrimColor = Color.Black.copy(alpha = if (sheetColors.isLight) 0.40f else 0.65f),
        dragHandle = { SettingsBottomSheetDragHandle(colors = sheetColors) },
        modifier = Modifier.testTag("studio_logo_customizer_dialog")
    ) {
        val animatedDismiss = com.example.ui.components.LocalBottomSheetDismiss.current ?: onDismiss
        StudioLogoCustomizerContent(
            studioItem = studioItem,
            initialConfig = initialConfig,
            stashDbApiKey = stashDbApiKey,
            isBetaTest = isBetaTest,
            onDismiss = animatedDismiss,
            onSave = onSave,
            modifier = Modifier
                .animateContentSize(animationSpec = com.example.ui.components.AppMotion.DefaultIntSizeSpec)
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .padding(horizontal = SettingsTokens.PageGutter)
                .padding(top = 4.dp, bottom = 16.dp)
        )
    }
}

@Composable
fun StudioLogoCustomizerContent(
    studioItem: CustomizableCatalogStudio,
    initialConfig: StudioLogoConfig,
    stashDbApiKey: String,
    isBetaTest: Boolean,
    onDismiss: () -> Unit,
    onSave: (StudioLogoConfig) -> Unit,
    onBack: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current

    var selectedEnabled by remember(studioItem.key, initialConfig) {
        mutableStateOf(initialConfig.enabled)
    }
    var selectedCorner by remember(studioItem.key, initialConfig) {
        mutableStateOf(initialConfig.corner)
    }
    var selectedXPos by remember(studioItem.key, initialConfig) {
        mutableFloatStateOf(initialConfig.xPos.coerceIn(0f, 1f))
    }
    var selectedYPos by remember(studioItem.key, initialConfig) {
        mutableFloatStateOf(initialConfig.yPos.coerceIn(0f, 1f))
    }
    var selectedScale by remember(studioItem.key, initialConfig) {
        mutableFloatStateOf(initialConfig.scale.coerceIn(0.01f, 1.6f))
    }
    var selectedShadowIntensity by remember(studioItem.key, initialConfig) {
        mutableFloatStateOf(initialConfig.shadowIntensity.coerceIn(0f, 1f))
    }
    var resolvedLogoUrl by remember(studioItem.key, studioItem.logoUrl) {
        mutableStateOf(
            studioItem.logoUrl?.takeIf { it.isNotBlank() }
                ?: StashDbApiService.getCachedStudioLogo(studioItem.name)
        )
    }
    var previewCoverUrl by remember(studioItem.key, studioItem.previewCoverUrl) {
        mutableStateOf(
            studioItem.previewCoverUrl?.trim()?.takeIf { it.isNotBlank() }
                ?: StashDbApiService.getCachedStudioLatestCover(studioItem.name)
        )
    }
    var isFetchingLatestCover by remember(studioItem.key, studioItem.previewCoverUrl) {
        mutableStateOf(previewCoverUrl.isNullOrBlank())
    }

    LaunchedEffect(studioItem.name, studioItem.logoUrl, studioItem.previewCoverUrl, studioItem.isJavStash) {
        if (previewCoverUrl.isNullOrBlank()) {
            val latestStashCover = StashDbApiService.resolveStudioLatestSceneCoverFromStashDb(
                studioName = studioItem.name,
                apiKey = stashDbApiKey,
                isJavStash = studioItem.isJavStash
            )
            if (!latestStashCover.isNullOrBlank()) {
                previewCoverUrl = latestStashCover
            }
        }
        isFetchingLatestCover = false

        if (resolvedLogoUrl.isNullOrBlank()) {
            resolvedLogoUrl = StashDbApiService.getCachedStudioLogo(studioItem.name)
                ?: StashDbApiService.resolveStudioLogoFromStashDb(
                    studioName = studioItem.name,
                    apiKey = stashDbApiKey,
                    isJavStash = studioItem.isJavStash
                )
        }
    }

    val draftConfig = StudioLogoConfig(
        corner = selectedCorner,
        scale = selectedScale.coerceIn(0.01f, 1.6f),
        shadowIntensity = selectedShadowIntensity.coerceIn(0f, 1f),
        shadowColorHex = "#000000",
        xPos = selectedXPos.coerceIn(0f, 1f),
        yPos = selectedYPos.coerceIn(0f, 1f),
        enabled = selectedEnabled,
        circleBgColorHex = initialConfig.circleBgColorHex
    )

    val effectivePreviewAspectRatio = remember(studioItem.previewAspectRatio, studioItem.isJavStash) {
        val ratio = studioItem.previewAspectRatio
        if (ratio.isFinite() && ratio > 0.4f) {
            ratio
        } else if (studioItem.isJavStash) {
            StashDbApiService.JAVSTASH_COVER_ASPECT_RATIO
        } else {
            16f / 9f
        }
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Pinned Header with Optional Back Arrow + Enable/Disable Switch (Locked 48.dp height for zero height shift)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (onBack != null) {
                    Box(
                        modifier = Modifier
                            .size(SettingsTokens.TopBarButtonSize)
                            .clip(CircleShape)
                            .clickable(onClick = onBack)
                            .testTag("studio_logo_customizer_back_button"),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = appIcon(AppIconRole.BACK),
                            contentDescription = "Back",
                            tint = palette.textPrimary,
                            modifier = Modifier.size(SettingsTokens.TopBarButtonIconSize)
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = studioItem.name,
                        color = palette.textPrimary,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (selectedEnabled) {
                            "Customize logo position, size & shadow"
                        } else {
                            "Logo is hidden on landscape cards"
                        },
                        color = if (selectedEnabled) palette.textSecondary else palette.textMuted,
                        fontSize = 12.5.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            AppSwitch(
                checked = selectedEnabled,
                onCheckedChange = { selectedEnabled = it },
                modifier = Modifier.testTag("dialog_studio_logo_enabled_switch")
            )
        }

            // Pinned Live Card Preview respecting the exact aspect ratio of the card (16:9 or JAV 545:366)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(effectivePreviewAspectRatio)
                    .clip(RoundedCornerShape(14.dp))
                    .background(
                        brush = Brush.linearGradient(
                            colors = listOf(
                                Color(0xFF1F222A),
                                Color(0xFF12141A),
                                Color(0xFF262936)
                            )
                        )
                    )
                    .border(1.dp, palette.border.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                    .testTag("studio_logo_live_preview_card")
            ) {
                val cleanCover = previewCoverUrl?.trim().orEmpty()
                if (cleanCover.isNotEmpty()) {
                    AsyncImage(
                        model = ImageRequest.Builder(context)
                            .data(cleanCover)
                            .crossfade(true)
                            .allowHardware(true)
                            .build(),
                        contentDescription = "${studioItem.name} Latest Scene Cover",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .privacyImageBlur(isBetaTest)
                    )
                    if (isBetaTest) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.72f))
                        )
                    }
                    // Subtle bottom-to-top vignette matching real landscape cards
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color.Black.copy(alpha = 0.14f),
                                    0.5f to Color.Transparent,
                                    1.0f to Color.Black.copy(alpha = 0.36f)
                                )
                            )
                    )
                } else {
                    val ratioLabel = if (kotlin.math.abs(effectivePreviewAspectRatio - StashDbApiService.JAVSTASH_COVER_ASPECT_RATIO) < 0.05f) {
                        "JAV Live Preview"
                    } else {
                        "16:9 Live Preview"
                    }
                    Text(
                        text = if (isFetchingLatestCover) "Loading latest ${studioItem.name} scene..." else ratioLabel,
                        color = palette.textMuted.copy(alpha = 0.55f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                LandscapeCardStudioLogoBadge(
                    studioLogoUrl = resolvedLogoUrl,
                    fallbackDrawableRes = studioItem.fallbackDrawableRes,
                    studioName = studioItem.name,
                    config = draftConfig,
                    alphaMultiplier = 1f,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Scrollable Controls Section
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .graphicsLayer { alpha = if (selectedEnabled) 1f else 0.55f }
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                    // 4-Corner Quick Presets Grid
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(22.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Corner Presets",
                                color = palette.textPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val isAtCornerPreset = kotlin.math.abs(selectedXPos - selectedCorner.defaultX) < 0.015f &&
                                kotlin.math.abs(selectedYPos - selectedCorner.defaultY) < 0.015f
                            Text(
                                text = if (isAtCornerPreset) selectedCorner.label else "${selectedCorner.label} (Custom X/Y)",
                                color = accent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        val rows = listOf(
                            listOf(StudioLogoCorner.TOP_LEFT, StudioLogoCorner.TOP_RIGHT),
                            listOf(StudioLogoCorner.BOTTOM_LEFT, StudioLogoCorner.BOTTOM_RIGHT)
                        )
                        rows.forEach { rowCorners ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(36.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                rowCorners.forEach { corner ->
                                    val isActiveQuadrant = selectedCorner == corner
                                    val isExactDefault = isActiveQuadrant &&
                                        kotlin.math.abs(selectedXPos - corner.defaultX) < 0.015f &&
                                        kotlin.math.abs(selectedYPos - corner.defaultY) < 0.015f
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(36.dp)
                                            .clip(RoundedCornerShape(11.dp))
                                            .clickable {
                                                selectedCorner = corner
                                                selectedXPos = corner.defaultX
                                                selectedYPos = corner.defaultY
                                            }
                                            .testTag("corner_option_${corner.name.lowercase()}"),
                                        shape = RoundedCornerShape(11.dp),
                                        color = when {
                                            isExactDefault -> accent.copy(alpha = 0.20f)
                                            isActiveQuadrant -> accent.copy(alpha = 0.10f)
                                            else -> palette.cardBg
                                        },
                                        border = BorderStroke(
                                            width = if (isActiveQuadrant) 1.2.dp else 1.dp,
                                            color = if (isActiveQuadrant) accent else palette.border.copy(alpha = 0.45f)
                                        )
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Text(
                                                text = corner.label,
                                                color = if (isActiveQuadrant) accent else palette.textPrimary,
                                                fontSize = 12.5.sp,
                                                fontWeight = if (isActiveQuadrant) FontWeight.Bold else FontWeight.Medium,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Horizontal Position (X: 0% Left - 100% Right)
                    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(28.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Horizontal Position (X)",
                                color = palette.textPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    modifier = Modifier
                                        .size(25.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            val nextX = (((selectedXPos - 0.02f) * 50f).roundToInt() / 50f).coerceIn(0f, 1f)
                                            selectedXPos = nextX
                                            selectedCorner = StudioLogoCorner.fromCoordinates(nextX, selectedYPos)
                                        }
                                        .testTag("studio_logo_x_minus"),
                                    shape = CircleShape,
                                    color = palette.cardBg,
                                    border = BorderStroke(1.dp, palette.border.copy(alpha = 0.5f))
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "−",
                                            color = palette.textPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                Text(
                                    text = "${(selectedXPos * 100f).roundToInt()}%",
                                    color = accent,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    modifier = Modifier.widthIn(min = 42.dp)
                                )

                                Surface(
                                    modifier = Modifier
                                        .size(25.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            val nextX = (((selectedXPos + 0.02f) * 50f).roundToInt() / 50f).coerceIn(0f, 1f)
                                            selectedXPos = nextX
                                            selectedCorner = StudioLogoCorner.fromCoordinates(nextX, selectedYPos)
                                        }
                                        .testTag("studio_logo_x_plus"),
                                    shape = CircleShape,
                                    color = palette.cardBg,
                                    border = BorderStroke(1.dp, palette.border.copy(alpha = 0.5f))
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "+",
                                            color = palette.textPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .padding(horizontal = 2.dp)
                        ) {
                            SmoothFluidSlider(
                                value = selectedXPos,
                                onValueChange = { newValue ->
                                    val nextX = newValue.coerceIn(0f, 1f)
                                    selectedXPos = nextX
                                    selectedCorner = StudioLogoCorner.fromCoordinates(nextX, selectedYPos)
                                },
                                valueRange = 0f..1f,
                                activeColor = accent,
                                inactiveTrackColor = palette.border.copy(alpha = 0.35f),
                                trackHeight = 8.dp,
                                thumbDiameter = 20.dp,
                                expandedThumbDiameter = 24.dp,
                                testTag = "studio_logo_x_slider",
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    // Vertical Position (Y: 0% Top - 100% Bottom)
                    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(28.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Vertical Position (Y)",
                                color = palette.textPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    modifier = Modifier
                                        .size(25.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            val nextY = (((selectedYPos - 0.02f) * 50f).roundToInt() / 50f).coerceIn(0f, 1f)
                                            selectedYPos = nextY
                                            selectedCorner = StudioLogoCorner.fromCoordinates(selectedXPos, nextY)
                                        }
                                        .testTag("studio_logo_y_minus"),
                                    shape = CircleShape,
                                    color = palette.cardBg,
                                    border = BorderStroke(1.dp, palette.border.copy(alpha = 0.5f))
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "−",
                                            color = palette.textPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                Text(
                                    text = "${(selectedYPos * 100f).roundToInt()}%",
                                    color = accent,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    modifier = Modifier.widthIn(min = 42.dp)
                                )

                                Surface(
                                    modifier = Modifier
                                        .size(25.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            val nextY = (((selectedYPos + 0.02f) * 50f).roundToInt() / 50f).coerceIn(0f, 1f)
                                            selectedYPos = nextY
                                            selectedCorner = StudioLogoCorner.fromCoordinates(selectedXPos, nextY)
                                        }
                                        .testTag("studio_logo_y_plus"),
                                    shape = CircleShape,
                                    color = palette.cardBg,
                                    border = BorderStroke(1.dp, palette.border.copy(alpha = 0.5f))
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "+",
                                            color = palette.textPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .padding(horizontal = 2.dp)
                        ) {
                            SmoothFluidSlider(
                                value = selectedYPos,
                                onValueChange = { newValue ->
                                    val nextY = newValue.coerceIn(0f, 1f)
                                    selectedYPos = nextY
                                    selectedCorner = StudioLogoCorner.fromCoordinates(selectedXPos, nextY)
                                },
                                valueRange = 0f..1f,
                                activeColor = accent,
                                inactiveTrackColor = palette.border.copy(alpha = 0.35f),
                                trackHeight = 8.dp,
                                thumbDiameter = 20.dp,
                                expandedThumbDiameter = 24.dp,
                                testTag = "studio_logo_y_slider",
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    // Size Scale Slider (1% - 160%) with quick step buttons
                    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(28.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Logo Size",
                                color = palette.textPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    modifier = Modifier
                                        .size(25.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            val stepped = ((selectedScale - 0.05f) * 20f).roundToInt() / 20f
                                            selectedScale = stepped.coerceIn(0.01f, 1.6f)
                                        }
                                        .testTag("studio_logo_scale_minus"),
                                    shape = CircleShape,
                                    color = palette.cardBg,
                                    border = BorderStroke(1.dp, palette.border.copy(alpha = 0.5f))
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "−",
                                            color = palette.textPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                Text(
                                    text = "${(selectedScale * 100f).roundToInt().coerceAtLeast(1)}%",
                                    color = accent,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    modifier = Modifier.widthIn(min = 42.dp)
                                )

                                Surface(
                                    modifier = Modifier
                                        .size(25.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            val stepped = ((selectedScale + 0.05f) * 20f).roundToInt() / 20f
                                            selectedScale = stepped.coerceIn(0.01f, 1.6f)
                                        }
                                        .testTag("studio_logo_scale_plus"),
                                    shape = CircleShape,
                                    color = palette.cardBg,
                                    border = BorderStroke(1.dp, palette.border.copy(alpha = 0.5f))
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "+",
                                            color = palette.textPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .padding(horizontal = 2.dp)
                        ) {
                            SmoothFluidSlider(
                                value = selectedScale,
                                onValueChange = { newValue ->
                                    selectedScale = newValue.coerceIn(0.01f, 1.6f)
                                },
                                valueRange = 0.01f..1.6f,
                                activeColor = accent,
                                inactiveTrackColor = palette.border.copy(alpha = 0.35f),
                                trackHeight = 8.dp,
                                thumbDiameter = 20.dp,
                                expandedThumbDiameter = 24.dp,
                                testTag = "studio_logo_scale_slider",
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    // Shadow Strength Slider (0% - 100%) with quick step buttons
                    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(28.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Shadow Strength",
                                color = palette.textPrimary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    modifier = Modifier
                                        .size(25.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            selectedShadowIntensity = (((selectedShadowIntensity - 0.05f) * 20f).roundToInt() / 20f).coerceIn(0f, 1f)
                                        }
                                        .testTag("studio_logo_shadow_minus"),
                                    shape = CircleShape,
                                    color = palette.cardBg,
                                    border = BorderStroke(1.dp, palette.border.copy(alpha = 0.5f))
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "−",
                                            color = palette.textPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }

                                Text(
                                    text = "${(selectedShadowIntensity * 100f).roundToInt()}%",
                                    color = accent,
                                    fontSize = 13.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    modifier = Modifier.widthIn(min = 42.dp)
                                )

                                Surface(
                                    modifier = Modifier
                                        .size(25.dp)
                                        .clip(CircleShape)
                                        .clickable {
                                            selectedShadowIntensity = (((selectedShadowIntensity + 0.05f) * 20f).roundToInt() / 20f).coerceIn(0f, 1f)
                                        }
                                        .testTag("studio_logo_shadow_plus"),
                                    shape = CircleShape,
                                    color = palette.cardBg,
                                    border = BorderStroke(1.dp, palette.border.copy(alpha = 0.5f))
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "+",
                                            color = palette.textPrimary,
                                            fontSize = 14.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                                .padding(horizontal = 2.dp)
                        ) {
                            SmoothFluidSlider(
                                value = selectedShadowIntensity,
                                onValueChange = { newValue ->
                                    selectedShadowIntensity = newValue.coerceIn(0f, 1f)
                                },
                                valueRange = 0f..1f,
                                activeColor = accent,
                                inactiveTrackColor = palette.border.copy(alpha = 0.35f),
                                trackHeight = 8.dp,
                                thumbDiameter = 20.dp,
                                expandedThumbDiameter = 24.dp,
                                testTag = "studio_logo_shadow_strength_slider",
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }

                // Pinned Dialog Actions (Reset / Cancel / Save)
                val studioDefaultConfig = remember(studioItem.key) {
                    defaultStudioLogoConfigFor(studioItem.key)
                }
                val isCurrentlyDefault = draftConfig.isDefaultFor(studioItem.key)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = {
                            selectedEnabled = studioDefaultConfig.enabled
                            selectedCorner = studioDefaultConfig.corner
                            selectedXPos = studioDefaultConfig.xPos
                            selectedYPos = studioDefaultConfig.yPos
                            selectedScale = studioDefaultConfig.scale
                            selectedShadowIntensity = studioDefaultConfig.shadowIntensity
                        },
                        enabled = !isCurrentlyDefault,
                        modifier = Modifier.testTag("studio_logo_reset_button")
                    ) {
                        Text(
                            text = "Reset Default",
                            color = if (!isCurrentlyDefault) accent else palette.textMuted.copy(alpha = 0.45f),
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }

                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = onDismiss) {
                            Text(
                                text = "Cancel",
                                color = palette.textSecondary,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1
                            )
                        }

                        Button(
                            onClick = { onSave(draftConfig) },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(containerColor = accent),
                            modifier = Modifier.testTag("studio_logo_save_button")
                        ) {
                            Text(
                                text = "Save",
                                color = Color.White,
                                fontSize = 13.5.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
}

private fun <T> MutableList<T>.move(fromIndex: Int, toIndex: Int) {
    if (fromIndex == toIndex || fromIndex !in indices || toIndex !in indices) return
    val item = removeAt(fromIndex)
    add(toIndex, item)
}

private enum class AddCatalogueSource {
    NONE,
    PORNHUB,
    XHAMSTER
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddCatalogueBottomSheet(
    viewModel: MainViewModel,
    existingPornhubCatalogues: List<com.example.network.CustomPornhubCatalogue>,
    existingXhamsterCatalogues: List<CustomXhamsterCatalogue>,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val haptic = LocalHapticFeedback.current
    val isBetaTest = LocalBetaTestPrivacy.current

    val phSearchQuery by viewModel.phPerformerSearchQuery.collectAsStateWithLifecycle()
    val phSearchResults by viewModel.phPerformerSearchResults.collectAsStateWithLifecycle()
    val isPhSearching by viewModel.isPhPerformerSearching.collectAsStateWithLifecycle()
    val phSearchError by viewModel.phPerformerSearchError.collectAsStateWithLifecycle()
    val isPhSearchNetworkError by viewModel.phPerformerSearchIsNetworkError.collectAsStateWithLifecycle()

    val xhSearchQuery by viewModel.xhPerformerSearchQuery.collectAsStateWithLifecycle()
    val xhSearchResults by viewModel.xhPerformerSearchResults.collectAsStateWithLifecycle()
    val isXhSearching by viewModel.isXhPerformerSearching.collectAsStateWithLifecycle()
    val xhSearchError by viewModel.xhPerformerSearchError.collectAsStateWithLifecycle()
    val isXhSearchNetworkError by viewModel.xhPerformerSearchIsNetworkError.collectAsStateWithLifecycle()

    var expandedSource by remember { mutableStateOf(AddCatalogueSource.NONE) }
    var pendingPornhubForConfirm by remember { mutableStateOf<PornhubPerformerSearchResult?>(null) }
    var pendingXhamsterForConfirm by remember { mutableStateOf<XhamsterPerformerSearchResult?>(null) }

    val existingPhIds = remember(existingPornhubCatalogues) {
        existingPornhubCatalogues.map { it.id.lowercase() }.toSet()
    }
    val existingXhIds = remember(existingXhamsterCatalogues) {
        existingXhamsterCatalogues.map { it.id.lowercase() }.toSet()
    }

    val settingsColors = rememberSettingsColors()
    com.example.ui.components.UnifiedAnimatedBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = settingsColors.background,
        contentColor = settingsColors.textPrimary,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        scrimColor = Color.Black.copy(alpha = if (settingsColors.isLight) 0.40f else 0.65f),
        dragHandle = { SettingsBottomSheetDragHandle(colors = settingsColors) },
        modifier = Modifier.testTag("add_catalogue_bottom_sheet")
    ) {
        BackHandler(enabled = expandedSource != AddCatalogueSource.NONE) {
            expandedSource = AddCatalogueSource.NONE
            viewModel.resetPornhubPerformerSearch()
            viewModel.resetXhamsterPerformerSearch()
        }
        val animatedDismiss = com.example.ui.components.LocalBottomSheetDismiss.current ?: onDismiss
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .animateContentSize(animationSpec = com.example.ui.components.AppMotion.DefaultIntSizeSpec)
                .padding(horizontal = SettingsTokens.PageGutter)
                .padding(top = 4.dp, bottom = 16.dp)
        ) {
            when (expandedSource) {
                AddCatalogueSource.NONE -> {
                    SettingsBottomSheetHeader(
                        title = "Add Catalogue",
                        subtitle = "Choose a source to add to Home",
                        onClose = animatedDismiss,
                        colors = settingsColors
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    GroupedCard(colors = settingsColors) {
                        SettingsBottomSheetOptionRow(
                            title = "Add From Pornhub",
                            subtitle = "Search models, pornstars & channels",
                            leadingContent = {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.95f))
                                        .border(1.dp, settingsColors.divider, CircleShape)
                                        .padding(7.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context)
                                            .data(PornhubScraper.PORNHUB_LANDSCAPE_LOGO_URL)
                                            .crossfade(true)
                                            .build(),
                                        contentDescription = "Pornhub Logo",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            },
                            showChevron = true,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                expandedSource = AddCatalogueSource.PORNHUB
                            },
                            colors = settingsColors,
                            modifier = Modifier.testTag("add_catalogue_from_pornhub_option")
                        )

                        SettingsDivider(colors = settingsColors)

                        SettingsBottomSheetOptionRow(
                            title = "Add From xHamster",
                            subtitle = "Search pornstars, creators & channels",
                            leadingContent = {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.95f))
                                        .border(1.dp, settingsColors.divider, CircleShape)
                                        .padding(7.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context)
                                            .data(XhamsterCatalogScraper.XHAMSTER_LOGO_URL)
                                            .crossfade(true)
                                            .build(),
                                        contentDescription = "xHamster Logo",
                                        contentScale = ContentScale.Fit,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            },
                            showChevron = true,
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                expandedSource = AddCatalogueSource.XHAMSTER
                            },
                            colors = settingsColors,
                            modifier = Modifier.testTag("add_catalogue_from_xhamster_option")
                        )
                    }
                }

                AddCatalogueSource.PORNHUB -> {
                    // Expanded Pornhub Search Mode (clean title-only header + unified capsule search field)
                    SettingsBottomSheetHeader(
                        title = "Add From Pornhub",
                        subtitle = null,
                        leadingAction = {
                            Box(
                                modifier = Modifier
                                    .size(SettingsTokens.TopBarButtonSize)
                                    .clip(CircleShape)
                                    .background(settingsColors.buttonContainer)
                                    .clickable {
                                        expandedSource = AddCatalogueSource.NONE
                                        viewModel.resetPornhubPerformerSearch()
                                    }
                                    .testTag("add_catalogue_back_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = appIcon(AppIconRole.BACK),
                                    contentDescription = "Back",
                                    tint = settingsColors.textPrimary,
                                    modifier = Modifier.size(SettingsTokens.TopBarButtonIconSize)
                                )
                            }
                        },
                        onClose = onDismiss,
                        colors = settingsColors
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    com.example.ui.components.SettingsCapsuleTextField(
                        value = phSearchQuery,
                        onValueChange = { next ->
                            viewModel.updatePornhubPerformerSearchQuery(next, immediate = false)
                        },
                        placeholder = "Search",
                        colors = settingsColors,
                        containerColor = settingsColors.cardContainer,
                        leadingIcon = {
                            Icon(
                                imageVector = appIcon(AppIconRole.SEARCH),
                                contentDescription = null,
                                tint = settingsColors.textSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                        },
                        trailingIcon = if (phSearchQuery.isNotEmpty()) {
                            {
                                IconButton(
                                    onClick = { viewModel.resetPornhubPerformerSearch() },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = appIcon(AppIconRole.CANCEL_CLOSE),
                                        contentDescription = "Clear search",
                                        tint = settingsColors.textSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        } else {
                            null
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                if (phSearchQuery.trim().length >= 2) {
                                    viewModel.updatePornhubPerformerSearchQuery(phSearchQuery, immediate = true)
                                }
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("pornhub_model_search_input")
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    if (isPhSearching && phSearchResults.isNotEmpty()) {
                        LinearProgressIndicator(
                            color = accent,
                            trackColor = accent.copy(alpha = 0.16f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .padding(bottom = 6.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 210.dp, max = 420.dp)
                    ) {
                        val trimmedQuery = phSearchQuery.trim()
                        when {
                            trimmedQuery.length < 2 -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 36.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = appIcon(AppIconRole.ACTOR),
                                        contentDescription = null,
                                        tint = palette.textMuted.copy(alpha = 0.6f),
                                        modifier = Modifier.size(34.dp)
                                    )
                                    Text(
                                        text = "Type at least 2 characters to search Pornhub models",
                                        color = palette.textSecondary,
                                        fontSize = 13.sp
                                    )
                                }
                            }

                            isPhSearching && phSearchResults.isEmpty() -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 42.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CircularProgressIndicator(
                                        color = accent,
                                        strokeWidth = 2.5.dp,
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Text(
                                        text = "Searching Pornhub models & performers...",
                                        color = palette.textSecondary,
                                        fontSize = 13.sp
                                    )
                                }
                            }

                            phSearchResults.isEmpty() -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 26.dp, horizontal = 12.dp)
                                        .testTag("pornhub_search_empty_or_error"),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = appIcon(
                                            if (isPhSearchNetworkError) AppIconRole.WARNING else AppIconRole.SEARCH_OFF
                                        ),
                                        contentDescription = null,
                                        tint = if (isPhSearchNetworkError) accent else palette.textMuted.copy(alpha = 0.7f),
                                        modifier = Modifier.size(34.dp)
                                    )
                                    Text(
                                        text = phSearchError ?: "No models or performers found",
                                        color = palette.textPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = "Try another spelling or paste the model's full profile link above.",
                                        color = palette.textSecondary,
                                        fontSize = 12.sp,
                                        textAlign = TextAlign.Center
                                    )
                                    Button(
                                        onClick = { viewModel.retryPornhubPerformerSearch() },
                                        shape = CircleShape,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = accent,
                                            contentColor = Color.White
                                        ),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("pornhub_search_retry_button")
                                    ) {
                                        Text("Retry", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            else -> {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("pornhub_model_search_results_list"),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    contentPadding = PaddingValues(bottom = 8.dp)
                                ) {
                                    itemsIndexed(
                                        items = phSearchResults,
                                        key = { index, perf -> "${perf.profileUrl}_$index" }
                                    ) { index, performer ->
                                        val candidateId = PornhubScraper.buildCustomCatalogueId(performer.name, performer.profileUrl)
                                        val isAlreadyAdded = existingPhIds.contains(candidateId.lowercase())

                                        PornhubPerformerSearchResultCard(
                                            performer = performer,
                                            isAdded = isAlreadyAdded,
                                            isBetaTest = isBetaTest,
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                pendingPornhubForConfirm = performer
                                            },
                                            modifier = Modifier.testTag("pornhub_performer_result_$index")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                AddCatalogueSource.XHAMSTER -> {
                    // Expanded xHamster Live Search Mode (clean title-only header + unified capsule search field)
                    SettingsBottomSheetHeader(
                        title = "Add From xHamster",
                        subtitle = null,
                        leadingAction = {
                            Box(
                                modifier = Modifier
                                    .size(SettingsTokens.TopBarButtonSize)
                                    .clip(CircleShape)
                                    .background(settingsColors.buttonContainer)
                                    .clickable {
                                        expandedSource = AddCatalogueSource.NONE
                                        viewModel.resetXhamsterPerformerSearch()
                                    }
                                    .testTag("add_xhamster_catalogue_back_button"),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = appIcon(AppIconRole.BACK),
                                    contentDescription = "Back",
                                    tint = settingsColors.textPrimary,
                                    modifier = Modifier.size(SettingsTokens.TopBarButtonIconSize)
                                )
                            }
                        },
                        onClose = onDismiss,
                        colors = settingsColors
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    com.example.ui.components.SettingsCapsuleTextField(
                        value = xhSearchQuery,
                        onValueChange = { next ->
                            viewModel.updateXhamsterPerformerSearchQuery(next, immediate = false)
                        },
                        placeholder = "Search",
                        colors = settingsColors,
                        containerColor = settingsColors.cardContainer,
                        leadingIcon = {
                            Icon(
                                imageVector = appIcon(AppIconRole.SEARCH),
                                contentDescription = null,
                                tint = settingsColors.textSecondary,
                                modifier = Modifier.size(19.dp)
                            )
                        },
                        trailingIcon = if (xhSearchQuery.isNotEmpty()) {
                            {
                                IconButton(
                                    onClick = { viewModel.resetXhamsterPerformerSearch() },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = appIcon(AppIconRole.CANCEL_CLOSE),
                                        contentDescription = "Clear search",
                                        tint = settingsColors.textSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        } else {
                            null
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                if (xhSearchQuery.trim().length >= 2) {
                                    viewModel.updateXhamsterPerformerSearchQuery(xhSearchQuery, immediate = true)
                                }
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("xhamster_model_search_input")
                    )

                    Spacer(modifier = Modifier.height(12.dp))

                    if (isXhSearching && xhSearchResults.isNotEmpty()) {
                        LinearProgressIndicator(
                            color = accent,
                            trackColor = accent.copy(alpha = 0.16f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(2.dp)
                                .padding(bottom = 6.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 210.dp, max = 420.dp)
                    ) {
                        val trimmedQuery = xhSearchQuery.trim()
                        when {
                            trimmedQuery.length < 2 -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 36.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = appIcon(AppIconRole.ACTOR),
                                        contentDescription = null,
                                        tint = palette.textMuted.copy(alpha = 0.6f),
                                        modifier = Modifier.size(34.dp)
                                    )
                                    Text(
                                        text = "Type at least 2 characters to search xHamster profiles",
                                        color = palette.textSecondary,
                                        fontSize = 13.sp,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }

                            isXhSearching && xhSearchResults.isEmpty() -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 42.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    CircularProgressIndicator(
                                        color = accent,
                                        strokeWidth = 2.5.dp,
                                        modifier = Modifier.size(28.dp)
                                    )
                                    Text(
                                        text = "Searching xHamster pornstars, creators & channels...",
                                        color = palette.textSecondary,
                                        fontSize = 13.sp,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }

                            xhSearchResults.isEmpty() -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 26.dp, horizontal = 12.dp)
                                        .testTag("xhamster_search_empty_or_error"),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = appIcon(
                                            if (isXhSearchNetworkError) AppIconRole.WARNING else AppIconRole.SEARCH_OFF
                                        ),
                                        contentDescription = null,
                                        tint = if (isXhSearchNetworkError) accent else palette.textMuted.copy(alpha = 0.7f),
                                        modifier = Modifier.size(34.dp)
                                    )
                                    Text(
                                        text = xhSearchError ?: "No pornstars, creators, or channels found",
                                        color = palette.textPrimary,
                                        fontSize = 14.sp,
                                        fontWeight = FontWeight.Medium,
                                        textAlign = TextAlign.Center
                                    )
                                    Text(
                                        text = "Try another spelling or paste the full xHamster profile link above.",
                                        color = palette.textSecondary,
                                        fontSize = 12.sp,
                                        textAlign = TextAlign.Center
                                    )
                                    Button(
                                        onClick = { viewModel.retryXhamsterPerformerSearch() },
                                        shape = CircleShape,
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = accent,
                                            contentColor = Color.White
                                        ),
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .testTag("xhamster_search_retry_button")
                                    ) {
                                        Text("Retry", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }

                            else -> {
                                LazyColumn(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("xhamster_model_search_results_list"),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                    contentPadding = PaddingValues(bottom = 8.dp)
                                ) {
                                    itemsIndexed(
                                        items = xhSearchResults,
                                        key = { index, perf -> "${perf.profileUrl}_$index" }
                                    ) { index, performer ->
                                        val candidateId = XhamsterCatalogScraper.buildCustomCatalogueId(performer.name, performer.profileUrl)
                                        val isAlreadyAdded = existingXhIds.contains(candidateId.lowercase())

                                        XhamsterPerformerSearchResultCard(
                                            performer = performer,
                                            isAdded = isAlreadyAdded,
                                            isBetaTest = isBetaTest,
                                            onClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                pendingXhamsterForConfirm = performer
                                            },
                                            modifier = Modifier.testTag("xhamster_performer_result_$index")
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    pendingPornhubForConfirm?.let { performer ->
        val candidateId = PornhubScraper.buildCustomCatalogueId(performer.name, performer.profileUrl)
        val alreadyExists = existingPhIds.contains(candidateId.lowercase())
        val confirmColors = rememberSettingsColors()
        SettingsModalBottomSheet(
            title = if (alreadyExists) "Update Catalogue" else "Add Catalogue",
            subtitle = "${performer.name} • Most Recent",
            onDismissRequest = { pendingPornhubForConfirm = null },
            colors = confirmColors,
            leadingAction = {
                PerformerAvatarBadge(
                    name = performer.name,
                    avatarUrl = performer.avatarUrl,
                    isBetaTest = isBetaTest,
                    size = 42.dp
                )
            },
            modifier = Modifier.testTag("confirm_add_pornhub_catalogue_dialog")
        ) {
            GroupedCard(
                colors = confirmColors,
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)
            ) {
                Text(
                    text = if (alreadyExists) {
                        "\"${performer.name}\" is already in your catalogues. Refresh and ensure it is enabled on Home?"
                    } else {
                        "Add \"${performer.name}\" as a new Pornhub catalogue on your Home screen?"
                    },
                    color = confirmColors.textSecondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            com.example.ui.components.SettingsBottomSheetActionRow(
                secondaryLabel = "Cancel",
                onSecondaryClick = { pendingPornhubForConfirm = null },
                primaryLabel = if (alreadyExists) "Confirm" else "Add",
                onPrimaryClick = {
                    viewModel.addCustomPornhubCatalogue(performer)
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    Toast.makeText(
                        context,
                        "${performer.name} added to Home",
                        Toast.LENGTH_SHORT
                    ).show()
                    pendingPornhubForConfirm = null
                    onDismiss()
                },
                useAccentPrimary = true,
                primaryTestTag = "confirm_add_pornhub_catalogue_button",
                colors = confirmColors
            )
        }
    }

    pendingXhamsterForConfirm?.let { performer ->
        val candidateId = XhamsterCatalogScraper.buildCustomCatalogueId(performer.name, performer.profileUrl)
        val alreadyExists = existingXhIds.contains(candidateId.lowercase())
        val confirmColors = rememberSettingsColors()
        SettingsModalBottomSheet(
            title = if (alreadyExists) "Update Catalogue" else "Add Catalogue",
            subtitle = "${performer.name} • ${performer.badgeType.ifBlank { "Pornstar" }}",
            onDismissRequest = { pendingXhamsterForConfirm = null },
            colors = confirmColors,
            leadingAction = {
                PerformerAvatarBadge(
                    name = performer.name,
                    avatarUrl = performer.avatarUrl,
                    isBetaTest = isBetaTest,
                    size = 42.dp
                )
            },
            modifier = Modifier.testTag("confirm_add_xhamster_catalogue_dialog")
        ) {
            GroupedCard(
                colors = confirmColors,
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 16.dp)
            ) {
                Text(
                    text = if (alreadyExists) {
                        "\"${performer.name}\" is already in your catalogues. Refresh and ensure it is enabled on Home?"
                    } else {
                        "Add \"${performer.name}\" as a new xHamster catalogue on your Home screen?"
                    },
                    color = confirmColors.textSecondary,
                    fontSize = 14.sp,
                    lineHeight = 20.sp
                )
            }
            Spacer(modifier = Modifier.height(14.dp))
            com.example.ui.components.SettingsBottomSheetActionRow(
                secondaryLabel = "Cancel",
                onSecondaryClick = { pendingXhamsterForConfirm = null },
                primaryLabel = if (alreadyExists) "Confirm" else "Add",
                onPrimaryClick = {
                    viewModel.addCustomXhamsterCatalogue(performer)
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    Toast.makeText(
                        context,
                        "${performer.name} added to Home",
                        Toast.LENGTH_SHORT
                    ).show()
                    pendingXhamsterForConfirm = null
                    onDismiss()
                },
                useAccentPrimary = true,
                primaryTestTag = "confirm_add_xhamster_catalogue_button",
                colors = confirmColors
            )
        }
    }
}

@Composable
private fun XhamsterPerformerSearchResultCard(
    performer: XhamsterPerformerSearchResult,
    isAdded: Boolean,
    isBetaTest: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    val metaLine = remember(performer.badgeType, performer.videosCount, performer.subscribers) {
        listOf(
            performer.badgeType.ifBlank { "Pornstar" },
            performer.videosCount.takeIf { it.isNotBlank() },
            performer.subscribers.takeIf { it.isNotBlank() }
        ).filterNotNull().joinToString(" • ")
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        PerformerAvatarBadge(
            name = performer.name,
            avatarUrl = performer.avatarUrl,
            isBetaTest = isBetaTest,
            size = 42.dp
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = performer.name,
                color = palette.textPrimary,
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (metaLine.isNotBlank()) {
                Text(
                    text = metaLine,
                    color = palette.textSecondary,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (isAdded) {
            Text(
                text = "Added",
                color = accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
        } else {
            Icon(
                imageVector = appIcon(AppIconRole.ADD),
                contentDescription = "Add ${performer.name}",
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun PornhubPerformerSearchResultCard(
    performer: PornhubPerformerSearchResult,
    isAdded: Boolean,
    isBetaTest: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 6.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        PerformerAvatarBadge(
            name = performer.name,
            avatarUrl = performer.avatarUrl,
            isBetaTest = isBetaTest,
            size = 42.dp
        )

        Text(
            text = performer.name,
            color = palette.textPrimary,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )

        if (isAdded) {
            Text(
                text = "Added",
                color = accent,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
        } else {
            Icon(
                imageVector = appIcon(AppIconRole.ADD),
                contentDescription = "Add ${performer.name}",
                tint = accent,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun PerformerAvatarBadge(
    name: String,
    avatarUrl: String,
    isBetaTest: Boolean,
    size: androidx.compose.ui.unit.Dp
) {
    val context = LocalContext.current
    val palette = LocalVaultPalette.current
    val accent = LocalAccentColor.current
    var imageError by remember(avatarUrl) { mutableStateOf(false) }

    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.25f),
                        palette.surface
                    )
                )
            )
            .border(1.dp, palette.border.copy(alpha = 0.55f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        if (avatarUrl.isNotBlank() && !imageError) {
            AsyncImage(
                model = ImageRequest.Builder(context)
                    .data(avatarUrl)
                    .crossfade(true)
                    .size(180, 180)
                    .build(),
                contentDescription = name,
                contentScale = ContentScale.Crop,
                onError = { imageError = true },
                modifier = Modifier
                    .fillMaxSize()
                    .privacyImageBlur(isBetaTest)
            )
        } else {
            val initials = remember(name) {
                name.trim()
                    .split(" ")
                    .take(2)
                    .mapNotNull { it.firstOrNull()?.uppercaseChar() }
                    .joinToString("")
                    .ifBlank { "P" }
            }
            Text(
                text = initials,
                color = accent,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

