package com.stickerforge.app.ui.viewmodel

import android.net.Uri
import com.stickerforge.app.model.PackSortOption
import com.stickerforge.app.model.StickerPack
import com.stickerforge.app.model.AppLanguage
import com.stickerforge.app.model.sortedByOption
import com.stickerforge.app.util.AppLocale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mock
import org.mockito.junit.MockitoJUnitRunner
import java.io.File

@RunWith(MockitoJUnitRunner::class)
class StickerViewModelTest {

    @Mock
    lateinit var mockUri: Uri

    @Mock
    lateinit var mockFile: File

    private lateinit var viewModel: StickerViewModel

    @Before
    fun setUp() {
        AppLocale.updateLanguage(AppLanguage.AUTO)
        viewModel = StickerViewModel()
    }

    @Test
    fun testInitialState() {
        val state = viewModel.uiState.value
        assertEquals(CurrentScreen.PACKS_LIST, state.currentScreen)
        assertTrue("Una instalacion limpia debe iniciar con 0 paquetes", state.packs.isEmpty())
    }

    @Test
    fun testPackSortingOptions() {
        val packA = StickerPack(id = "1", name = "Alpha", createdAt = 100L, updatedAt = 300L)
        val packB = StickerPack(id = "2", name = "Zeta", createdAt = 200L, updatedAt = 100L)
        val packC = StickerPack(id = "3", name = "Medio", createdAt = 300L, updatedAt = 200L)
        val list = listOf(packA, packB, packC)

        assertEquals(listOf("Alpha", "Medio", "Zeta"), list.sortedByOption(PackSortOption.NAME_ASC).map { it.name })
        assertEquals(listOf("Zeta", "Medio", "Alpha"), list.sortedByOption(PackSortOption.NAME_DESC).map { it.name })
        assertEquals(listOf("Medio", "Zeta", "Alpha"), list.sortedByOption(PackSortOption.CREATED_DESC).map { it.name })
        assertEquals(listOf("Alpha", "Zeta", "Medio"), list.sortedByOption(PackSortOption.CREATED_ASC).map { it.name })
        assertEquals(listOf("Alpha", "Medio", "Zeta"), list.sortedByOption(PackSortOption.UPDATED_DESC).map { it.name })
        assertEquals(listOf("Zeta", "Medio", "Alpha"), list.sortedByOption(PackSortOption.UPDATED_ASC).map { it.name })
    }

    @Test
    fun testDeleteStickerConfirmationToggleAndReset() {
        assertFalse(viewModel.uiState.value.skipDeleteStickerConfirm)
        viewModel.setSkipDeleteStickerConfirm(true)
        assertTrue(viewModel.uiState.value.skipDeleteStickerConfirm)

        viewModel.setAppLanguage(AppLanguage.SPANISH)
        viewModel.resetDeleteStickerConfirm()
        assertFalse(viewModel.uiState.value.skipDeleteStickerConfirm)
        assertEquals("Confirmacion al eliminar stickers restablecida", viewModel.uiState.value.statusMessage)

        viewModel.setAppLanguage(AppLanguage.ENGLISH)
        viewModel.resetDeleteStickerConfirm()
        assertEquals("Sticker deletion confirmation restored", viewModel.uiState.value.statusMessage)
    }

    @Test
    fun testSetAppLanguageUpdatesStateAndLocale() {
        viewModel.setAppLanguage(AppLanguage.ENGLISH)
        assertEquals(AppLanguage.ENGLISH, viewModel.uiState.value.appLanguage)
        assertTrue(AppLocale.isEnglish)

        viewModel.setAppLanguage(AppLanguage.SPANISH)
        assertEquals(AppLanguage.SPANISH, viewModel.uiState.value.appLanguage)
        assertFalse(AppLocale.isEnglish)

        viewModel.setAppLanguage(AppLanguage.AUTO)
        assertEquals(AppLanguage.AUTO, viewModel.uiState.value.appLanguage)
    }

    @Test
    fun testBatchUpdateAndDeletePacks() {
        viewModel.createNewPack("Pack Uno", publisher = "Autor A", isAnimated = false)
        val id1 = viewModel.uiState.value.activePack.id
        Thread.sleep(450)
        viewModel.createNewPack("Pack Dos", publisher = "Autor B", isAnimated = false)
        val id2 = viewModel.uiState.value.activePack.id

        viewModel.batchUpdatePacks(setOf(id1, id2), newName = null, newPublisher = "ZNK Batch")
        val updated = viewModel.uiState.value.packs
        assertEquals("Pack Uno", updated.first { it.id == id1 }.name)
        assertEquals("ZNK Batch", updated.first { it.id == id1 }.publisher)
        assertEquals("ZNK Batch", updated.first { it.id == id2 }.publisher)

        viewModel.deletePacks(setOf(id1, id2))
        assertTrue(viewModel.uiState.value.packs.isEmpty())
    }

    @Test
    fun testCreateAnimatedPackWithCustomMaxDuration() {
        viewModel.createNewPack("Pack Corto", isAnimated = true, maxDurationMs = 4500L)
        val pack = viewModel.uiState.value.activePack
        assertTrue(pack.isAnimated)
        assertEquals(4500L, pack.effectiveMaxDurationMs)

        Thread.sleep(450)
        viewModel.createNewPack("Pack Clamped", isAnimated = true, maxDurationMs = 15000L)
        assertEquals(9600L, viewModel.uiState.value.activePack.effectiveMaxDurationMs)
    }

    @Test
    fun testCreateNewPackDebounce() {
        val createdFirst = viewModel.createNewPack("Pack Alpha", isAnimated = false)
        assertTrue("La primera creacion debe ser exitosa", createdFirst)

        // Intento inmediato de creacion (simulando spam de clics)
        val createdSpam = viewModel.createNewPack("Pack Spam", isAnimated = false)
        assertFalse("El spam inmediato debe ser bloqueado por debounce", createdSpam)
    }

    @Test
    fun testPackTypeDistinction() {
        viewModel.createNewPack("Pack Estatico", isAnimated = false)
        Thread.sleep(450)
        viewModel.createNewPack("Pack Animado", isAnimated = true)

        val state = viewModel.uiState.value
        val animatedPacks = state.packs.filter { it.isAnimated }
        val staticPacks = state.packs.filter { !it.isAnimated }

        assertEquals(1, animatedPacks.size)
        assertEquals("Pack Animado", animatedPacks.first().name)
        assertTrue(animatedPacks.first().isAnimated)

        assertTrue(staticPacks.any { it.name == "Pack Estatico" && !it.isAnimated })
    }

    @Test
    fun testPackFilterAndSearch() {
        viewModel.createNewPack("Gatitos Tiernos", isAnimated = false)
        Thread.sleep(450)
        viewModel.createNewPack("Perritos Animados", isAnimated = true)

        // Filtro por tipo
        viewModel.setFilter(PackFilter.STATIC)
        var filtered = viewModel.uiState.value.filteredPacks
        assertTrue(filtered.all { !it.isAnimated })

        viewModel.setFilter(PackFilter.ANIMATED)
        filtered = viewModel.uiState.value.filteredPacks
        assertTrue(filtered.all { it.isAnimated })

        // Filtro no exportados (pendientes)
        viewModel.setFilter(PackFilter.NOT_EXPORTED)
        filtered = viewModel.uiState.value.filteredPacks
        assertTrue(filtered.all { !it.isExportedToWhatsApp })

        // Filtro con busqueda
        viewModel.setFilter(PackFilter.ALL)
        viewModel.setSearchQuery("Gatitos")
        filtered = viewModel.uiState.value.filteredPacks
        assertEquals(1, filtered.size)
        assertEquals("Gatitos Tiernos", filtered.first().name)
    }

    @Test
    fun testDeletePack() {
        viewModel.createNewPack("Pack Para Borrar", isAnimated = false)
        val packId = viewModel.uiState.value.activePack.id

        viewModel.deletePack(packId)
        val exists = viewModel.uiState.value.packs.any { it.id == packId }
        assertFalse("El pack debe haberse eliminado", exists)
    }

    @Test
    fun testPackPublisherCustomization() {
        viewModel.createNewPack("Pack Personalizado", publisher = "Artista ZNK", isAnimated = false)
        val pack = viewModel.uiState.value.activePack
        assertEquals("Pack Personalizado", pack.name)
        assertEquals("Artista ZNK", pack.publisher)

        viewModel.updatePackDetails(pack.id, "Pack Renombrado", "Nuevo Artista")
        val updatedPack = viewModel.uiState.value.activePack
        assertEquals("Pack Renombrado", updatedPack.name)
        assertEquals("Nuevo Artista", updatedPack.publisher)
    }

    @Test
    fun testUpdateDialogVisibilityControls() {
        assertFalse(viewModel.uiState.value.isUpdateDialogVisible)
        viewModel.showUpdateDialog()
        // Como availableUpdate es null inicialmente, isUpdateDialogVisible sigue false
        assertFalse(viewModel.uiState.value.isUpdateDialogVisible)

        viewModel.dismissUpdateDialog()
        assertFalse(viewModel.uiState.value.isUpdateDialogVisible)
    }

    @Test
    fun testDismissUpdateMessages() {
        viewModel.dismissUpdateStatusMessage()
        val state = viewModel.uiState.value
        assertEquals(null, state.updateStatusMessage)
        assertEquals(null, state.updateErrorMessage)
    }

    @Test
    fun testMoveStickerSuccess() {
        viewModel.createNewPack("Origen", isAnimated = false)
        val fromPackId = viewModel.uiState.value.activePack.id
        Thread.sleep(450)
        viewModel.createNewPack("Destino", isAnimated = false)
        val toPackId = viewModel.uiState.value.activePack.id

        val fakeSticker = com.stickerforge.app.model.PackStickerItem(
            id = "test-sticker-1",
            sourceUri = mockUri,
            processedSticker = com.stickerforge.app.model.ProcessedSticker(
                file = mockFile,
                uri = mockUri,
                sizeBytes = 1024L
            ),
            isAnimated = false,
            name = "Sticker Movible"
        )

        // Simular que el pack de origen tiene el sticker
        val currentState = viewModel.uiState.value
        val fromPackWithSticker = currentState.packs.first { it.id == fromPackId }.copy(
            stickers = listOf(fakeSticker)
        )
        val packsUpdated = currentState.packs.map { if (it.id == fromPackId) fromPackWithSticker else it }
        // Actualizamos estado interno para la prueba
        val field = StickerViewModel::class.java.getDeclaredField("_uiState")
        field.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        val stateFlow = field.get(viewModel) as kotlinx.coroutines.flow.MutableStateFlow<StickerUiState>
        stateFlow.value = currentState.copy(packs = packsUpdated)

        var successDestination = ""
        val result = viewModel.moveStickerToPack(
            sticker = fakeSticker,
            fromPackId = fromPackId,
            toPackId = toPackId,
            onSuccess = { successDestination = it }
        )

        assertTrue("El movimiento debe ser exitoso", result)
        assertEquals("Destino", successDestination)

        val updatedPacks = viewModel.uiState.value.packs
        val updatedFrom = updatedPacks.first { it.id == fromPackId }
        val updatedTo = updatedPacks.first { it.id == toPackId }

        assertFalse("El sticker ya no debe estar en el paquete origen", updatedFrom.stickers.any { it.id == "test-sticker-1" })
        assertTrue("El sticker debe estar en el paquete destino", updatedTo.stickers.any { it.id == "test-sticker-1" })
    }

    @Test
    fun testMoveStickerIncompatibleFormatRejected() {
        viewModel.createNewPack("Origen Estatico", isAnimated = false)
        val fromPackId = viewModel.uiState.value.activePack.id
        Thread.sleep(450)
        viewModel.createNewPack("Destino Animado", isAnimated = true)
        val toPackId = viewModel.uiState.value.activePack.id

        val staticSticker = com.stickerforge.app.model.PackStickerItem(
            id = "static-1",
            sourceUri = mockUri,
            processedSticker = com.stickerforge.app.model.ProcessedSticker(
                file = mockFile,
                uri = mockUri,
                sizeBytes = 1024L
            ),
            isAnimated = false
        )

        viewModel.setAppLanguage(AppLanguage.SPANISH)
        var errorMessage = ""
        val result = viewModel.moveStickerToPack(
            sticker = staticSticker,
            fromPackId = fromPackId,
            toPackId = toPackId,
            onError = { errorMessage = it }
        )

        assertFalse("No se debe permitir mover sticker estatico a pack animado", result)
        assertTrue("Debe informar la incompatibilidad en espanol", errorMessage.contains("animado") || errorMessage.contains("estatico"))

        viewModel.setAppLanguage(AppLanguage.ENGLISH)
        var englishError = ""
        viewModel.moveStickerToPack(
            sticker = staticSticker,
            fromPackId = fromPackId,
            toPackId = toPackId,
            onError = { englishError = it }
        )
        assertTrue("Debe informar la incompatibilidad en ingles", englishError.contains("animated") || englishError.contains("static"))
    }

    @Test
    fun testPlaceholderPropertiesOnStickerPack() {
        val realSticker = com.stickerforge.app.model.PackStickerItem(
            id = "real-1",
            sourceUri = mockUri,
            processedSticker = com.stickerforge.app.model.ProcessedSticker(
                file = mockFile,
                uri = mockUri,
                sizeBytes = 1024L
            ),
            isAnimated = false,
            isPlaceholder = false,
            emojis = listOf("😀")
        )

        val placeholderSticker1 = com.stickerforge.app.model.PackStickerItem(
            id = "placeholder-1",
            sourceUri = mockUri,
            processedSticker = com.stickerforge.app.model.ProcessedSticker(
                file = mockFile,
                uri = mockUri,
                sizeBytes = 512L
            ),
            isAnimated = false,
            isPlaceholder = true,
            emojis = listOf("⬜")
        )

        val placeholderSticker2 = com.stickerforge.app.model.PackStickerItem(
            id = "placeholder-2",
            sourceUri = mockUri,
            processedSticker = com.stickerforge.app.model.ProcessedSticker(
                file = mockFile,
                uri = mockUri,
                sizeBytes = 512L
            ),
            isAnimated = false,
            isPlaceholder = true,
            emojis = listOf("⬜")
        )

        val pack = com.stickerforge.app.model.StickerPack(
            id = "test-pack-placeholders",
            name = "Pack de Prueba",
            stickers = listOf(realSticker, placeholderSticker1, placeholderSticker2)
        )

        assertEquals("El total de stickers debe ser 3", 3, pack.count)
        assertEquals("Debe tener 1 sticker real", 1, pack.realCount)
        assertEquals("Debe tener 2 stickers placeholder", 2, pack.placeholderCount)
        assertTrue("Debe cumplir la condicion de cantidad para exportar (>=3)", pack.canExportCount)
        assertEquals("Faltan 2 para llegar al minimo de 3 reales", 2, pack.remainingToMin)
        assertTrue("Todos los stickers tienen emojis validos", pack.allStickersHaveEmojis)
    }

    @Test
    fun testBalancePlaceholdersCleansWhenThreeOrMoreRealStickers() {
        val context = org.mockito.Mockito.mock(android.content.Context::class.java)

        val realStickers = (1..3).map { index ->
            com.stickerforge.app.model.PackStickerItem(
                id = "real-$index",
                sourceUri = mockUri,
                processedSticker = com.stickerforge.app.model.ProcessedSticker(
                    file = mockFile,
                    uri = mockUri,
                    sizeBytes = 1024L
                ),
                isAnimated = false,
                isPlaceholder = false
            )
        }

        val dummyPlaceholder = com.stickerforge.app.model.PackStickerItem(
            id = "placeholder-old",
            sourceUri = mockUri,
            processedSticker = com.stickerforge.app.model.ProcessedSticker(
                file = mockFile,
                uri = mockUri,
                sizeBytes = 512L
            ),
            isAnimated = false,
            isPlaceholder = true
        )

        val packWithThreeRealAndOnePlaceholder = com.stickerforge.app.model.StickerPack(
            id = "pack-3-real",
            stickers = realStickers + dummyPlaceholder
        )

        val balanced = viewModel.balancePlaceholders(context, packWithThreeRealAndOnePlaceholder)
        assertEquals("Al tener 3 reales, los placeholders deben eliminarse", 3, balanced.stickers.size)
        assertEquals(0, balanced.placeholderCount)
        assertEquals(3, balanced.realCount)
    }

    @Test
    fun testBalancePlaceholdersCleansWhenZeroRealStickers() {
        val context = org.mockito.Mockito.mock(android.content.Context::class.java)

        val dummyPlaceholder = com.stickerforge.app.model.PackStickerItem(
            id = "placeholder-old",
            sourceUri = mockUri,
            processedSticker = com.stickerforge.app.model.ProcessedSticker(
                file = mockFile,
                uri = mockUri,
                sizeBytes = 512L
            ),
            isAnimated = false,
            isPlaceholder = true
        )

        val emptyPackWithPlaceholder = com.stickerforge.app.model.StickerPack(
            id = "pack-empty",
            stickers = listOf(dummyPlaceholder)
        )

        val balanced = viewModel.balancePlaceholders(context, emptyPackWithPlaceholder)
        assertEquals("Al tener 0 reales, no debe haber placeholders", 0, balanced.stickers.size)
        assertEquals(0, balanced.placeholderCount)
        assertEquals(0, balanced.realCount)
    }

    @Test
    fun testAnimatedPlaceholderPropertiesOnAnimatedPack() {
        val realAnimatedSticker = com.stickerforge.app.model.PackStickerItem(
            id = "real-anim-1",
            sourceUri = mockUri,
            processedSticker = com.stickerforge.app.model.ProcessedSticker(
                file = mockFile,
                uri = mockUri,
                sizeBytes = 2048L
            ),
            isAnimated = true,
            isPlaceholder = false,
            emojis = listOf("✨")
        )

        val placeholderAnim1 = com.stickerforge.app.model.PackStickerItem(
            id = "placeholder-anim-1",
            sourceUri = mockUri,
            processedSticker = com.stickerforge.app.model.ProcessedSticker(
                file = mockFile,
                uri = mockUri,
                sizeBytes = 1024L
            ),
            isAnimated = true,
            isPlaceholder = true,
            emojis = listOf("⬜")
        )

        val placeholderAnim2 = com.stickerforge.app.model.PackStickerItem(
            id = "placeholder-anim-2",
            sourceUri = mockUri,
            processedSticker = com.stickerforge.app.model.ProcessedSticker(
                file = mockFile,
                uri = mockUri,
                sizeBytes = 1024L
            ),
            isAnimated = true,
            isPlaceholder = true,
            emojis = listOf("⬜")
        )

        val animatedPack = com.stickerforge.app.model.StickerPack(
            id = "animated-pack-placeholders",
            name = "Pack Animado de Prueba",
            isAnimated = true,
            stickers = listOf(realAnimatedSticker, placeholderAnim1, placeholderAnim2)
        )

        assertEquals("El total de stickers debe ser 3", 3, animatedPack.count)
        assertEquals("Debe tener 1 sticker real", 1, animatedPack.realCount)
        assertEquals("Debe tener 2 stickers placeholder", 2, animatedPack.placeholderCount)
        assertTrue("Todos los stickers de un pack animado deben ser animados", animatedPack.stickers.all { it.isAnimated })
        assertTrue("Debe cumplir la condicion de cantidad para exportar (>=3)", animatedPack.canExportCount)
    }

    @Test
    fun testBalancePlaceholdersPurgesIncompatibleStaticPlaceholdersFromAnimatedPack() {
        val context = org.mockito.Mockito.mock(android.content.Context::class.java)

        val realAnimatedSticker = com.stickerforge.app.model.PackStickerItem(
            id = "real-anim-1",
            sourceUri = mockUri,
            processedSticker = com.stickerforge.app.model.ProcessedSticker(
                file = mockFile,
                uri = mockUri,
                sizeBytes = 2048L
            ),
            isAnimated = true,
            isPlaceholder = false
        )

        val staticPlaceholder = com.stickerforge.app.model.PackStickerItem(
            id = "static-placeholder-in-anim-pack",
            sourceUri = mockUri,
            processedSticker = com.stickerforge.app.model.ProcessedSticker(
                file = mockFile,
                uri = mockUri,
                sizeBytes = 512L
            ),
            isAnimated = false, // Incompatible con pack animado!
            isPlaceholder = true
        )

        val animatedPackWithStaticPlaceholder = com.stickerforge.app.model.StickerPack(
            id = "pack-anim-incompatible",
            isAnimated = true,
            stickers = listOf(realAnimatedSticker, staticPlaceholder)
        )

        val balanced = viewModel.balancePlaceholders(context, animatedPackWithStaticPlaceholder)
        // El placeholder estático incompatible debe ser descartado
        assertFalse("El placeholder estatico debe ser purgado de un pack animado", balanced.stickers.any { it.isPlaceholder && !it.isAnimated })
    }
}
