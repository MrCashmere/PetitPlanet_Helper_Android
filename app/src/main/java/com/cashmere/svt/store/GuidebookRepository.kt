package com.cashmere.svt.store

import android.content.Context
import com.cashmere.svt.model.Guidebook
import com.cashmere.svt.model.NeighborGiftSearchIndex
import com.cashmere.svt.model.readCatalog
import com.cashmere.svt.model.readRecipes
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.IOException

data class GuidebookState(
    val book: Guidebook = Guidebook(emptyList(), emptyList()),
    val ready: Boolean = false,
    val failed: Boolean = false,
    val giftSearchIndex: NeighborGiftSearchIndex? = null
)

object GuidebookRepository {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val current = MutableStateFlow(GuidebookState())
    val state = current.asStateFlow()
    private var job: Job? = null

    @Synchronized
    fun preload(context: Context) {
        if (current.value.ready || job?.isActive == true) return
        val assets = context.applicationContext.assets
        current.value = GuidebookState()
        job = scope.launch {
            try {
                val book = coroutineScope {
                    val recipes = async(Dispatchers.IO) {
                        assets.open("data/planet-recipes.json").bufferedReader().use(::readRecipes)
                            .also { rows ->
                                require(rows.isNotEmpty())
                                rows.forEach { it.searchText }
                            }
                    }
                    val catalog = async(Dispatchers.IO) {
                        assets.open("data/planet-catalog.json").bufferedReader().use(::readCatalog)
                            .also { rows -> rows.forEach { it.searchText } }
                    }
                    Guidebook(recipes.await(), catalog.await())
                }
                current.value = GuidebookState(
                    book,
                    ready = true,
                    giftSearchIndex = NeighborGiftSearchIndex(book.catalog, book.recipes)
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: IOException) {
                current.value = GuidebookState(failed = true)
            } catch (_: RuntimeException) {
                current.value = GuidebookState(failed = true)
            }
        }
    }
}
